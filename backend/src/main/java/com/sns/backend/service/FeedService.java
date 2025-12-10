// src/main/java/com/sns/backend/service/FeedService.java
package com.sns.backend.service;

import com.sns.backend.dto.FeedDTO;
import com.sns.backend.entity.*;
import com.sns.backend.infra.S3Uploader;
import com.sns.backend.repository.*;
import com.sns.backend.util.HashtagParser;
import com.sns.backend.util.MentionParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static com.sns.backend.util.TxUtils.afterCommit;

@Slf4j
@Service
@RequiredArgsConstructor
public class FeedService {

    private static final double EPS = 0.00010; // ~11m, 좌표 중복 판정

    private final FeedRepository feedRepository;
    private final UserRepository userRepository;
    private final FollowRepository followRepository;

    private final HashtagRepository hashtagRepository;
    private final FeedHashtagRepository feedHashtagRepository;
    private final FeedMentionRepository feedMentionRepository;

    private final HashtagParser hashtagParser;
    private final MentionParser mentionParser;

    // 이미지/스토리지
    private final ImageRepository imageRepository;
    private final S3Uploader s3Uploader;

    // 장소
    private final PlaceRepository placeRepository;
    private final FeedPlaceRepository feedPlaceRepository;

    // 통계용
    private final FeedLikeRepository feedLikeRepository;
    private final CommentRepository commentRepository;

    // 알림
    private final NotificationService notificationService;

    /* ================= 생성 (텍스트-only) ================= */
    @Transactional
    public Feed create(FeedDTO.Request dto, Long currentUserId) {
        User user = userRepository.findById(currentUserId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Feed feed = new Feed();
        feed.setUser(user);
        feed.setTitle(dto.getTitle());
        feed.setContent(dto.getContent());
        applyCost(feed, dto.getCostAmount(), dto.getCostCurrency());

        Feed saved = feedRepository.save(feed);

        // 태그/멘션
        List<String> tags = (dto.getHashtags() != null && !dto.getHashtags().isEmpty())
                ? hashtagParser.normalize(dto.getHashtags())
                : new ArrayList<>(hashtagParser.extract(safeJoin(dto.getTitle(), dto.getContent())));
        List<String> handles = normalizeHandles(dto.getMentions(), dto.getTitle(), dto.getContent());

        upsertFeedHashtags(saved, tags);
        rebuildFeedMentions(saved, handles, currentUserId);

        // 프런트에서 보낸 장소 저장 (linkType/seq/clientTempId 반영)
        if (dto.getPlaces() != null && !dto.getPlaces().isEmpty()) {
            List<FeedDTO.PlaceParam> deduped = dedupePlaceParams(dto.getPlaces());
            persistPlaces(saved, deduped); // linkType 정책 포함
        }

        // 커밋 후 알림
        afterCommit(() -> {
            try {
                notificationService.notifyFeedPublished(
                        user.getUserId(),
                        user.getDisplayName(),
                        saved.getFeedId()
                );
            } catch (Exception e) {
                log.warn("[notifyFeedPublished] failed feedId={}, err={}", saved.getFeedId(), e.toString());
            }
        });

        // 최신 로딩
        return feedRepository.findByFeedId(saved.getFeedId())
                .orElseThrow(() -> new IllegalStateException("Feed reload failed"));
    }

    /* ========== 생성(이미지 포함) (기존 API 유지) ========== */
    @Transactional
    public FeedDTO.UpsertResponse createWithImages(FeedDTO.Request dto, List<MultipartFile> images, Long currentUserId) {
        // 1) 텍스트/태그/멘션/장소 저장
        Feed saved = create(dto, currentUserId);

        // 2) 외부 URL 저장(선택)
        if (dto.getImageUrls() != null && !dto.getImageUrls().isEmpty()) {
            for (String url : dto.getImageUrls()) {
                if (url == null || url.isBlank()) continue;
                Image entity = Image.builder()
                        .feed(saved)
                        .imageUrl(url)
                        .imageKey(null)
                        .createdAt(LocalDateTime.now())
                        .build();
                imageRepository.save(entity);
                saved.getImages().add(entity);
            }
        }

        // 3) 멀티파트 업로드 + clientTempId
        Map<String, Image> byTemp = saveImagesWithClientTemp(saved, images);

        // 4) 사후 매칭(clientTempId)
        if (!byTemp.isEmpty()) {
            List<FeedPlace> fps = feedPlaceRepository.findByFeed_FeedId(saved.getFeedId());
            for (FeedPlace fp : fps) {
                if (fp.getImage() != null) continue;
                String t = fp.getClientTempId();
                if (t == null || t.isBlank()) continue;
                Image img = byTemp.get(t);
                if (img != null) fp.setImage(img);
            }
        }

        return wrapUpsert(saved, byTemp);
    }

    /* ========== 새 API: (meta + files) 원샷 생성 ========== */
    @Transactional
    public FeedDTO.UpsertResponse createOneShotWithClientTemp(FeedDTO.Request meta, List<MultipartFile> files, Long currentUserId) {
        // 1) 본문/태그/멘션/장소(임시) 저장
        Feed saved = create(meta, currentUserId);

        // 2) 파일 업로드 + clientTempId
        Map<String, Image> imageByTemp = saveImagesWithClientTemp(saved, files);

        // 3) 장소 전량 재구성(동일 정책)
        feedPlaceRepository.deleteByFeed_FeedId(saved.getFeedId());

        List<FeedDTO.PlaceParam> inputPlaces = (meta.getPlaces() == null) ? List.of() : meta.getPlaces();
        List<FeedDTO.PlaceParam> deduped = dedupePlaceParams(inputPlaces);

        for (FeedDTO.PlaceParam p : deduped) {
            if (p == null || p.getLat() == null || p.getLng() == null) continue;

            FeedPlace.LinkType lt = parseLinkType(p.getLinkType(), p.getManual());

            Image imageRef = null;
            if (p.getImageId() != null) {
                Image img = imageRepository.findById(p.getImageId())
                        .orElseThrow(() -> new IllegalArgumentException("Image not found: " + p.getImageId()));
                if (!Objects.equals(img.getFeed().getFeedId(), saved.getFeedId())) {
                    throw new AccessDeniedException("Image does not belong to this feed");
                }
                imageRef = img;
            } else if (p.getClientTempId() != null && !p.getClientTempId().isBlank()) {
                imageRef = imageByTemp.get(p.getClientTempId());
            }

            // 핵심: AUTO_STRICT 는 이미지 없으면 생성 스킵
            if (imageRef == null && lt == FeedPlace.LinkType.AUTO_STRICT) {
                continue;
            }

            Place place = upsertPlaceByLatLng(
                    p.getLat(), p.getLng(),
                    p.getName(), p.getAddress(),
                    p.getProvider(), p.getProviderPlaceId()
            );

            int seq = Optional.ofNullable(p.getSeq()).orElse(0);
            linkFeedPlace(saved, place, seq, imageRef, p.getClientTempId(), lt);
        }

        return wrapUpsert(saved, imageByTemp);
    }

    /* ================= 수정 (텍스트-only) ================= */
    @Transactional
    public Feed update(Long feedId, FeedDTO.Request dto, Long currentUserId) {
        Feed feed = feedRepository.findById(feedId)
                .orElseThrow(() -> new IllegalArgumentException("Feed not found"));
        if (!Objects.equals(feed.getUser().getUserId(), currentUserId)) {
            throw new AccessDeniedException("You do not have permission to update this feed");
        }

        feed.setTitle(dto.getTitle());
        feed.setContent(dto.getContent());
        applyCost(feed, dto.getCostAmount(), dto.getCostCurrency());

        // 태그/멘션 갱신
        List<String> tags = (dto.getHashtags() != null && !dto.getHashtags().isEmpty())
                ? hashtagParser.normalize(dto.getHashtags())
                : new ArrayList<>(hashtagParser.extract(safeJoin(dto.getTitle(), dto.getContent())));
        List<String> handles = normalizeHandles(dto.getMentions(), dto.getTitle(), dto.getContent());

        rebuildFeedHashtags(feed, tags);
        rebuildFeedMentions(feed, handles, currentUserId);

        // 장소 전량 교체 — linkType 정책 반영
        if (dto.getPlaces() != null) {
            feedPlaceRepository.deleteByFeed_FeedId(feed.getFeedId());
            List<FeedDTO.PlaceParam> deduped = dedupePlaceParams(dto.getPlaces());
            persistPlaces(feed, deduped);
        }

        feedRepository.save(feed);

        return feedRepository.findByFeedId(feed.getFeedId())
                .orElseThrow(() -> new IllegalStateException("Feed reload failed"));
    }

    /* ========== 수정(이미지 포함) ========== */
    @Transactional
    public FeedDTO.UpsertResponse updateWithImages(Long feedId, FeedDTO.Request dto, List<MultipartFile> newImages, Long currentUserId) {
        Feed updated = update(feedId, dto, currentUserId);

        // 요청 중복 차단
        final Set<String> seenUrlsInReq = new HashSet<>();

        // 1) 이미지 삭제 (linkType 정책)
        if (dto.getImageIdsToDelete() != null && !dto.getImageIdsToDelete().isEmpty()) {
            for (Long imageId : dto.getImageIdsToDelete()) {
                if (imageId == null) continue;

                Image img = imageRepository.findById(imageId)
                        .orElseThrow(() -> new IllegalArgumentException("Image not found: " + imageId));
                if (!Objects.equals(img.getFeed().getFeedId(), updated.getFeedId())) {
                    throw new AccessDeniedException("Image does not belong to this feed");
                }

                // 연결 해제/삭제
                List<FeedPlace> links = feedPlaceRepository
                        .findAllByFeed_FeedIdAndImage_ImageId(updated.getFeedId(), imageId);
                for (FeedPlace fp : links) {
                    switch (fp.getLinkType()) {
                        case MANUAL, AUTO_LOOSE -> {
                            fp.setImage(null);
                            fp.setClientTempId(null);
                            feedPlaceRepository.save(fp);
                        }
                        case AUTO_STRICT -> feedPlaceRepository.delete(fp);
                    }
                }

                // S3 삭제
                if (img.getImageKey() != null && !img.getImageKey().isBlank()) {
                    try { s3Uploader.delete(img.getImageKey()); }
                    catch (Exception e) { log.warn("S3 delete failed (continue). key={}, msg={}", img.getImageKey(), e.getMessage()); }
                }
                updated.getImages().remove(img);
                img.setFeed(null);
                imageRepository.delete(img);
            }
        }

        // 2) 외부 URL 추가
        if (dto.getImageUrls() != null && !dto.getImageUrls().isEmpty()) {
            for (String raw : dto.getImageUrls()) {
                if (raw == null) continue;
                String url = raw.trim();
                if (url.isEmpty()) continue;

                if (!seenUrlsInReq.add(url)) {
                    log.warn("[updateWithImages] duplicate url in request. skip url={}", url);
                    continue;
                }
                if (imageRepository.existsByFeed_FeedIdAndImageUrl(updated.getFeedId(), url)) {
                    log.warn("[updateWithImages] duplicate url in DB. skip feedId={}, url={}", updated.getFeedId(), url);
                    continue;
                }

                Image entity = Image.builder()
                        .feed(updated)
                        .imageUrl(url)
                        .imageKey(null)
                        .createdAt(LocalDateTime.now())
                        .build();
                imageRepository.save(entity);
                updated.getImages().add(entity);
            }
        }

        // 3) 새 멀티파트 이미지 추가 + clientTempId
        Map<String, Image> byTemp = saveImagesWithClientTemp(updated, newImages);

        // 4) 사후 매칭(clientTempId)
        if (!byTemp.isEmpty()) {
            try {
                List<FeedPlace> fps = feedPlaceRepository.findByFeed_FeedId(updated.getFeedId());
                for (FeedPlace fp : fps) {
                    if (fp.getImage() != null) continue;
                    String t = fp.getClientTempId();
                    if (t == null || t.isBlank()) continue;
                    Image img = byTemp.get(t);
                    if (img != null) fp.setImage(img);
                }
            } catch (Exception e) {
                log.warn("[updateWithImages] clientTempId auto-link skipped. feedId={}, err={}", updated.getFeedId(), e.toString());
            }
        }

        return wrapUpsert(updated, byTemp);
    }

    /* ========== 수정(원샷) — ✅ 스냅샷 승계 적용 ========== */
    @Transactional
    public FeedDTO.UpsertResponse updateOneShotWithClientTemp(
            Long feedId,
            FeedDTO.Request meta,
            List<MultipartFile> files,
            Long currentUserId
    ) {
        // 0) 피드/권한
        Feed feed = feedRepository.findByIdWithImages(feedId)
                .orElseThrow(() -> new IllegalArgumentException("Feed not found: " + feedId));
        if (!Objects.equals(feed.getUser().getUserId(), currentUserId)) {
            throw new AccessDeniedException("You do not have permission to update this feed");
        }

        // ✅ 0-1) 기존 링크 스냅샷 (삭제/재구성하기 전에)
        Map<String, OldLink> oldByKey = new LinkedHashMap<>();
        {
            List<FeedPlace> existing = feedPlaceRepository.findAllByFeed_FeedIdWithPlaceAndImage(feed.getFeedId());
            for (FeedPlace fp : existing) {
                Place pl = fp.getPlace();
                String key = placeKeyOf(pl);
                Long imgId = (fp.getImage() != null) ? fp.getImage().getImageId() : null;
                oldByKey.put(key, new OldLink(imgId, fp.getLinkType()));
            }
        }

        // 1) 기본 필드
        feed.setTitle(meta.getTitle());
        feed.setContent(meta.getContent());
        applyCost(feed, meta.getCostAmount(), meta.getCostCurrency());

        // 2) 해시태그/멘션
        List<String> tags = (meta.getHashtags() != null && !meta.getHashtags().isEmpty())
                ? hashtagParser.normalize(meta.getHashtags())
                : new ArrayList<>(hashtagParser.extract(safeJoin(meta.getTitle(), meta.getContent())));
        rebuildFeedHashtags(feed, tags);

        List<String> handles = normalizeHandles(meta.getMentions(), meta.getTitle(), meta.getContent());
        rebuildFeedMentions(feed, handles, currentUserId);

        // 3) 이미지 삭제(선처리)
        Set<Long> deleteSet = new HashSet<>();
        if (meta.getImageIdsToDelete() != null) {
            for (Long imageId : meta.getImageIdsToDelete()) {
                if (imageId == null) continue;
                deleteSet.add(imageId);

                Image img = imageRepository.findById(imageId)
                        .orElseThrow(() -> new IllegalArgumentException("Image not found: " + imageId));
                if (!Objects.equals(img.getFeed().getFeedId(), feed.getFeedId())) {
                    throw new AccessDeniedException("Image does not belong to this feed");
                }

                // 연결 unlink/삭제 (linkType 별)
                List<FeedPlace> links = feedPlaceRepository
                        .findAllByFeed_FeedIdAndImage_ImageId(feed.getFeedId(), imageId);
                for (FeedPlace fp : links) {
                    switch (fp.getLinkType()) {
                        case MANUAL, AUTO_LOOSE -> {
                            fp.setImage(null);
                            fp.setClientTempId(null);
                            feedPlaceRepository.save(fp);
                        }
                        case AUTO_STRICT -> feedPlaceRepository.delete(fp);
                    }
                }

                // S3 삭제
                if (img.getImageKey() != null && !img.getImageKey().isBlank()) {
                    try { s3Uploader.delete(img.getImageKey()); }
                    catch (Exception e) { log.warn("S3 delete failed (continue). key={}, msg={}", img.getImageKey(), e.getMessage()); }
                }
                imageRepository.delete(img);
            }
        }

        // 4) 새 파일 업로드 & clientTempId 매핑
        Map<String, Image> uploadedByTempId = new HashMap<>();
        if (files != null && !files.isEmpty()) {
            List<S3Uploader.UploadedImage> uploaded = new ArrayList<>();
            try {
                for (MultipartFile mf : files) {
                    if (mf == null || mf.isEmpty()) continue;
                    validateImage(mf);

                    String clientTempId = extractClientTempId(mf.getOriginalFilename());
                    if (clientTempId == null || clientTempId.isBlank()) {
                        log.warn("[updateOneShot] missing clientTempId in filename={}", mf.getOriginalFilename());
                    }

                    byte[] bytes = mf.getBytes();
                    S3Uploader.UploadedImage ui = s3Uploader.upload(
                            new InMemoryMultipart(mf.getOriginalFilename(), mf.getContentType(), bytes),
                            feed.getFeedId()
                    );
                    uploaded.add(ui);

                    Image entity = Image.builder()
                            .feed(feed)
                            .imageUrl(ui.getUrl())
                            .imageKey(ui.getKey())
                            .clientTempId(clientTempId)
                            .createdAt(LocalDateTime.now())
                            .build();
                    imageRepository.save(entity);

                    if (clientTempId != null && !clientTempId.isBlank()) {
                        uploadedByTempId.put(clientTempId, entity);
                    }
                }
            } catch (RuntimeException | IOException e) {
                log.error("[updateOneShot] upload/save failed feedId={}, err={}", feed.getFeedId(), e.toString(), e);
                for (S3Uploader.UploadedImage ui : uploaded) {
                    try { s3Uploader.delete(ui.getKey()); } catch (Exception ignore) {}
                }
                throw new RuntimeException(e);
            }
        }

        // 5) 장소 전량 재구성 (동일 정책) — ✅ 스냅샷 승계
        feedPlaceRepository.deleteByFeed_FeedId(feed.getFeedId());

        List<FeedDTO.PlaceParam> inputPlaces = (meta.getPlaces() == null) ? List.of() : meta.getPlaces();
        List<FeedDTO.PlaceParam> deduped = dedupePlaceParams(inputPlaces);

        for (FeedDTO.PlaceParam p : deduped) {
            if (p == null || p.getLat() == null || p.getLng() == null) continue;

            // 삭제될 이미지 참조 장소 스킵
            if (p.getImageId() != null && deleteSet.contains(p.getImageId())) continue;

            // (1) 링크타입: 요청값 우선, 없으면 스냅샷 승계, 그래도 없으면 기본
            FeedPlace.LinkType ltReq = (p.getLinkType() != null && !p.getLinkType().isBlank())
                    ? parseLinkType(p.getLinkType(), p.getManual())
                    : null;
            FeedPlace.LinkType lt = ltReq;
            if (lt == null) {
                OldLink old = oldByKey.get(placeKeyOf(p));
                if (old != null && old.linkType != null) {
                    lt = old.linkType;
                }
            }
            if (lt == null) lt = parseLinkType(null, p.getManual()); // 기본(AUTO_STRICT or MANUAL by legacy)

            // (2) 이미지: 요청 imageId/Temp 매핑 → 없으면 스냅샷 이미지 승계(단, 삭제셋이면 제외)
            Image imageRef = null;
            if (p.getImageId() != null) {
                Image img = imageRepository.findById(p.getImageId())
                        .orElseThrow(() -> new IllegalArgumentException("Image not found: " + p.getImageId()));
                if (!Objects.equals(img.getFeed().getFeedId(), feed.getFeedId())) {
                    throw new AccessDeniedException("Image does not belong to this feed");
                }
                imageRef = img;
            } else if (p.getClientTempId() != null && !p.getClientTempId().isBlank()) {
                imageRef = uploadedByTempId.get(p.getClientTempId());
            } else {
                OldLink old = oldByKey.get(placeKeyOf(p));
                if (old != null && old.imageId != null && !deleteSet.contains(old.imageId)) {
                    imageRef = imageRepository.getReferenceById(old.imageId);
                }
            }

            // (3) STRICT 정책: 최종적으로 이미지 없으면 스킵
            if (imageRef == null && lt == FeedPlace.LinkType.AUTO_STRICT) {
                continue;
            }

            Place place = upsertPlaceByLatLng(
                    p.getLat(), p.getLng(),
                    p.getName(), p.getAddress(),
                    p.getProvider(), p.getProviderPlaceId()
            );

            int seq = Optional.ofNullable(p.getSeq()).orElse(0);
            linkFeedPlace(feed, place, seq, imageRef, p.getClientTempId(), lt);
        }

        // 6) 응답 래핑
        return wrapUpsert(feed, uploadedByTempId);
    }

    /* ================= 조회/검색/삭제 (기존 유지) ================= */
    public Optional<Feed> get(Long feedId, Long meUserIdOrNull) {
        return feedRepository.findByFeedId(feedId)
                .filter(f -> canView(f, meUserIdOrNull));
    }

    public List<String> getTagsForFeed(Long feedId) {
        return feedHashtagRepository.findAllByFeed_FeedId(feedId).stream()
                .map(fh -> fh.getHashtag().getTag())
                .toList();
    }

    public List<FeedDTO.Mention> getMentionsForFeed(Long feedId) {
        return feedMentionRepository.findAllByFeed_FeedId(feedId).stream()
                .map(fm -> FeedDTO.Mention.builder()
                        .userId(fm.getUser().getUserId())
                        .loginId(fm.getUser().getLoginId())
                        .displayName(fm.getUser().getDisplayName())
                        .build())
                .toList();
    }

    public Page<Feed> searchByTitle(Long meOrNull, String titleKeyword, Pageable pageable) {
        Long me = (meOrNull == null) ? -1L : meOrNull;
        String pattern = toLikeContainPattern(titleKeyword);
        return feedRepository.findVisibleFeedsByTitleLike(me, pattern, pageable);
    }

    @Transactional
    public void delete(Long feedId, Long currentUserId) {
        Feed feed = feedRepository.findByFeedId(feedId)
                .orElseThrow(() -> new IllegalArgumentException("Feed not found"));
        if (!Objects.equals(feed.getUser().getUserId(), currentUserId)) {
            throw new AccessDeniedException("You do not have permission to delete this feed");
        }

        if (feed.getImages() != null && !feed.getImages().isEmpty()) {
            for (Image img : feed.getImages()) {
                String key = img.getImageKey();
                if (key != null && !key.isBlank()) {
                    try { s3Uploader.delete(key); } catch (Exception e) {
                        log.warn("S3 delete failed (continue). key={}, msg={}", img.getImageKey(), e.getMessage());
                    }
                }
            }
        }
        // 연결된 장소는 cascade/orphan 설정에 따름
        feedRepository.delete(feed);
    }

    public List<Long> getFollowedUserIds(Long currentUserId) {
        return followRepository.findFollowedUserIdsByFollowerId(currentUserId);
    }

    public List<Feed> getVisibleFeeds(Long currentUserId, List<Long> followedUserIds) {
        return feedRepository.findVisibleFeeds(currentUserId);
    }

    public List<Feed> findFeedsByHashtag(Long me, String tag) {
        Long viewer = (me == null) ? -1L : me;
        String normalized = (tag == null) ? "" : tag.replaceFirst("^#", "").toLowerCase(Locale.ROOT);
        return feedRepository.findVisibleFeedsByHashtag(viewer, normalized);
    }

    @Transactional
    public void deleteImage(Long feedId, Long imageId, Long currentUserId) {
        Feed feed = feedRepository.findByFeedId(feedId)
                .orElseThrow(() -> new IllegalArgumentException("Feed not found"));
        if (!Objects.equals(feed.getUser().getUserId(), currentUserId)) {
            throw new AccessDeniedException("You do not have permission to modify this feed");
        }

        Image img = imageRepository.findById(imageId)
                .orElseThrow(() -> new IllegalArgumentException("Image not found"));
        if (!Objects.equals(img.getFeed().getFeedId(), feedId)) {
            throw new AccessDeniedException("Image does not belong to this feed");
        }

        // linkType 정책대로 정리
        List<FeedPlace> links = feedPlaceRepository
                .findAllByFeed_FeedIdAndImage_ImageId(feed.getFeedId(), imageId);
        for (FeedPlace fp : links) {
            switch (fp.getLinkType()) {
                case MANUAL, AUTO_LOOSE -> {
                    fp.setImage(null);
                    fp.setClientTempId(null);
                    feedPlaceRepository.save(fp);
                }
                case AUTO_STRICT -> feedPlaceRepository.delete(fp);
            }
        }

        // S3 삭제
        String key = img.getImageKey();
        if (key != null && !key.isBlank()) {
            try { s3Uploader.delete(key); }
            catch (Exception e) { log.warn("S3 delete failed (continue). key={}, msg={}", key, e.getMessage()); }
        }

        // 관계 제거 + 이미지 삭제
        feed.getImages().remove(img);
        img.setFeed(null);
        imageRepository.delete(img);
    }

    /* ================== 통계 포함 응답 ================== */

    @Transactional(readOnly = true)
    public List<FeedDTO.Response> getVisibleFeedsWithStats(Long currentUserId) {
        List<Feed> feeds = feedRepository.findVisibleFeeds(currentUserId);
        return mapFeedsToResponses(feeds, currentUserId);
    }

    @Transactional(readOnly = true)
    public Page<FeedDTO.Response> searchByTitleWithStats(Long meOrNull, String titleKeyword, Pageable pageable) {
        Page<Feed> page = searchByTitle(meOrNull, titleKeyword, pageable);
        List<Feed> content = page.getContent();
        List<FeedDTO.Response> mapped = mapFeedsToResponses(content, meOrNull);

        Map<Long, FeedDTO.Response> byId = new HashMap<>(content.size());
        for (int i = 0; i < content.size(); i++) {
            byId.put(content.get(i).getFeedId(), mapped.get(i));
        }
        return page.map(f -> byId.get(f.getFeedId()));
    }

    private List<FeedDTO.Response> mapFeedsToResponses(List<Feed> feeds, Long currentUserId) {
        if (feeds == null || feeds.isEmpty()) return Collections.emptyList();

        List<Long> feedIds = feeds.stream().map(Feed::getFeedId).toList();

        Map<Long, Long> likeCounts = feedLikeRepository.countByFeedIds(feedIds).stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> (Long) row[1]
                ));

        Set<Long> likedSet = (currentUserId == null)
                ? Collections.emptySet()
                : new HashSet<>(feedLikeRepository.findLikedFeedIdsByUser(feedIds, currentUserId));

        Map<Long, Long> commentCounts = commentRepository.countByFeedIds(feedIds).stream()
                .collect(Collectors.toMap(
                        row -> (Long) row[0],
                        row -> (Long) row[1]
                ));

        List<FeedDTO.Response> result = new ArrayList<>(feeds.size());
        for (Feed f : feeds) {
            Long id = f.getFeedId();
            List<String> tags = getTagsForFeed(id);
            List<FeedDTO.Mention> mentions = getMentionsForFeed(id);

            long lc = likeCounts.getOrDefault(id, 0L);
            long cc = commentCounts.getOrDefault(id, 0L);
            boolean liked = likedSet.contains(id);

            FeedDTO.Response dto = FeedDTO.Response.fromEntity(f, tags, mentions)
                    .withStats(lc, liked, cc);
            result.add(dto);
        }
        return result;
    }

    /* ================= 태그/멘션 helpers ================= */
    @Transactional
    void upsertFeedHashtags(Feed feed, List<String> tags) {
        if (tags == null || tags.isEmpty()) return;

        LinkedHashSet<String> uniqTags = new LinkedHashSet<>(tags);
        Set<Long> seenHashtagIds = new HashSet<>();

        for (String tag : uniqTags) {
            if (tag == null || tag.isBlank()) continue;

            Hashtag h = hashtagRepository.findByTag(tag).orElse(null);
            if (h == null) {
                try {
                    h = hashtagRepository.save(Hashtag.builder().tag(tag).build());
                } catch (DataIntegrityViolationException e) {
                    h = hashtagRepository.findByTag(tag).orElseThrow();
                }
            }

            if (!seenHashtagIds.add(h.getHashtagId())) continue;

            try {
                feedHashtagRepository.save(FeedHashtag.builder().feed(feed).hashtag(h).build());
            } catch (DataIntegrityViolationException ignore) { }
        }
    }

    @Transactional
    void rebuildFeedHashtags(Feed feed, List<String> tags) {
        feedHashtagRepository.deleteByFeed_FeedId(feed.getFeedId());
        feedHashtagRepository.flush();
        upsertFeedHashtags(feed, tags);
    }

    void rebuildFeedMentions(Feed feed, List<String> handles, Long currentUserId) {
        feedMentionRepository.deleteByFeed_FeedId(feed.getFeedId());
        if (handles == null || handles.isEmpty()) {
            log.info("[mention] no handles extracted. feedId={}", feed.getFeedId());
            return;
        }
        List<String> lower = handles.stream().map(this::safeLower).toList();
        List<User> users = userRepository.findByLoginIdInLower(lower);
        Map<String, User> byLower = users.stream()
                .collect(Collectors.toMap(u -> safeLower(u.getLoginId()), u -> u, (a, b) -> a, LinkedHashMap::new));

        int saved = 0;
        for (String handle : lower) {
            User u = byLower.get(handle);
            if (u == null) continue;
            if (Objects.equals(u.getUserId(), currentUserId)) continue;
            try {
                feedMentionRepository.save(FeedMention.builder().feed(feed).user(u).build());
                saved++;
            } catch (DataIntegrityViolationException ignore) {}
        }
        log.info("[mention] insertedRows={} feedId={}", saved, feed.getFeedId());
    }

    /* ================= 장소 helpers ================= */

    /** 저장 전 중복 제거(좌표/이름/외부ID) */
    private List<FeedDTO.PlaceParam> dedupePlaceParams(List<FeedDTO.PlaceParam> raw) {
        if (raw == null || raw.isEmpty()) return Collections.emptyList();

        List<FeedDTO.PlaceParam> out = new ArrayList<>();
        for (FeedDTO.PlaceParam p : raw) {
            if (p == null) continue;

            boolean dup = false;
            for (FeedDTO.PlaceParam q : out) {
                // providerPlaceId 같은 경우 동일 장소로 간주
                if (notBlank(p.getProviderPlaceId()) && notBlank(q.getProviderPlaceId())) {
                    if (p.getProviderPlaceId().trim().equals(q.getProviderPlaceId().trim())) {
                        dup = true; break;
                    }
                }
                // 둘 다 좌표가 있으면 좌표 중복
                if (p.getLat() != null && p.getLng() != null && q.getLat() != null && q.getLng() != null) {
                    if (Math.abs(p.getLat() - q.getLat()) < EPS &&
                            Math.abs(p.getLng() - q.getLng()) < EPS) {
                        dup = true; break;
                    }
                }
                // 둘 다 좌표가 없으면 이름 정규화로 중복
                if ((p.getLat() == null || p.getLng() == null) &&
                        (q.getLat() == null || q.getLng() == null)) {
                    if (normalize(p.getName()).equals(normalize(q.getName()))) {
                        dup = true; break;
                    }
                }
            }
            if (!dup) out.add(p);
        }
        return out;
    }

    /** 프런트가 보낸 장소들을 linkType 정책대로 연결 */
    private void persistPlaces(Feed feed, List<FeedDTO.PlaceParam> places) {
        if (places == null || places.isEmpty()) return;

        Set<Integer> seenSeq = new HashSet<>();
        int next = currentMaxPlaceSeq(feed.getFeedId()) + 1;

        for (FeedDTO.PlaceParam p : places) {
            if (p == null || p.getLat() == null || p.getLng() == null) continue;

            FeedPlace.LinkType lt = parseLinkType(p.getLinkType(), p.getManual());

            // 생성 단계에선 보통 image null(사후 매칭 전) → AUTO_STRICT 는 스킵
            if (lt == FeedPlace.LinkType.AUTO_STRICT) {
                // 업로드 후 원샷 경로에서 재구성 시점에 다시 평가
                continue;
            }

            Place place = upsertPlaceByLatLng(
                    p.getLat(), p.getLng(),
                    p.getName(), p.getAddress(),
                    p.getProvider(), p.getProviderPlaceId()
            );

            Integer desired = p.getSeq();
            int seq = (desired != null) ? desired : next++;
            while (!seenSeq.add(seq)) seq = next++;

            linkFeedPlace(feed, place, seq, null, p.getClientTempId(), lt);
        }
    }

    /** 같은 feed 내 현재 최대 seq 반환(없으면 -1) */
    private int currentMaxPlaceSeq(Long feedId) {
        Integer max = feedPlaceRepository.findMaxSeqByFeedId(feedId);
        return (max == null) ? -1 : max;
    }

    /** Feed ↔ Place 연결(FeedPlace 생성) — image null 가능, linkType 반영 */
    private FeedPlace linkFeedPlace(
            Feed feed,
            Place place,
            int seq,
            Image image,              // 사후 매칭 전이면 null 가능
            String clientTempId,
            FeedPlace.LinkType linkType
    ) {
        FeedPlace fp = FeedPlace.builder()
                .feed(feed)
                .place(place)
                .seq(seq)
                .image(image)
                .clientTempId((clientTempId == null || clientTempId.isBlank()) ? null : clientTempId.trim())
                .linkType(linkType)
                .isManual(linkType == FeedPlace.LinkType.MANUAL) // 구버전 호환
                .build();

        feedPlaceRepository.save(fp);
        return fp;
    }

    private FeedPlace.LinkType parseLinkType(String linkTypeStr, Boolean manualLegacy) {
        if (linkTypeStr != null && !linkTypeStr.isBlank()) {
            try {
                return FeedPlace.LinkType.valueOf(linkTypeStr.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignore) { /* fallback below */ }
        }
        if (Boolean.TRUE.equals(manualLegacy)) return FeedPlace.LinkType.MANUAL;
        return FeedPlace.LinkType.AUTO_STRICT; // 기본
    }

    /** provider+id 우선, 그다음 근접(lat/lng) 매칭, 없으면 신규 생성 */
    private Place upsertPlaceByLatLng(
            double lat, double lng,
            String name, String address,
            String provider, String providerPlaceId
    ) {
        // provider 문자열 → Enum 안전 변환
        Place.Provider providerEnum = null;
        if (provider != null && !provider.isBlank()) {
            try {
                providerEnum = Place.Provider.valueOf(provider.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignore) {
                providerEnum = null;
            }
        }

        // 1) provider+id 우선
        if (providerEnum != null && notBlank(providerPlaceId)) {
            Optional<Place> byKey = placeRepository.findByProviderAndProviderPlaceId(providerEnum, providerPlaceId.trim());
            if (byKey.isPresent()) return byKey.get();
        }

        // 2) 근접 매칭(~20m)
        Optional<Place> nearby = placeRepository.findFirstByLatBetweenAndLngBetween(
                lat - 0.0002, lat + 0.0002, lng - 0.0002, lng + 0.0002
        );
        if (nearby.isPresent()) return nearby.get();

        // 3) 신규 생성
        return placeRepository.save(Place.builder()
                .name((name == null || name.isBlank()) ? "사진 위치" : name.trim())
                .address((address == null || address.isBlank()) ? null : address.trim())
                .lat(lat)
                .lng(lng)
                .provider(providerEnum)
                .providerPlaceId(notBlank(providerPlaceId) ? providerPlaceId.trim() : null)
                .build());
    }

    /* ================= 이미지 helpers ================= */

    // filename("i-1.jpg") → clientTempId("i-1")
    private Map<String, Image> saveImagesWithClientTemp(Feed feed, List<MultipartFile> files) {
        Map<String, Image> map = new HashMap<>();
        if (files == null || files.isEmpty()) return map;

        List<S3Uploader.UploadedImage> uploaded = new ArrayList<>();
        try {
            for (MultipartFile mf : files) {
                if (mf == null || mf.isEmpty()) continue;
                validateImage(mf);

                final String original = mf.getOriginalFilename();
                final String clientTempId = extractClientTempId(original);

                byte[] bytes = mf.getBytes();
                S3Uploader.UploadedImage ui = s3Uploader.upload(
                        new InMemoryMultipart(original, mf.getContentType(), bytes),
                        feed.getFeedId()
                );
                uploaded.add(ui);

                Image entity = Image.builder()
                        .feed(feed)
                        .clientTempId(clientTempId)
                        .imageUrl(ui.getUrl())
                        .imageKey(ui.getKey())
                        .createdAt(LocalDateTime.now())
                        .build();
                imageRepository.save(entity);
                feed.getImages().add(entity);

                if (clientTempId != null && !clientTempId.isBlank()) {
                    map.put(clientTempId, entity);
                }
            }
        } catch (RuntimeException | java.io.IOException e) {
            for (S3Uploader.UploadedImage ui : uploaded) {
                try { s3Uploader.delete(ui.getKey()); } catch (Exception ignore) {}
            }
            throw new RuntimeException(e);
        }
        return map;
    }

    private String extractClientTempId(String filename) {
        if (filename == null) return null;
        String f = filename.trim();
        if (f.isEmpty()) return null;
        int dot = f.lastIndexOf('.');
        return (dot > 0) ? f.substring(0, dot) : f;
    }

    /* ================= 공통 helpers ================= */

    private void applyCost(Feed feed, BigDecimal amount, String currency) {
        feed.setCostAmount(amount == null ? null : amount.doubleValue());
        feed.setCostCurrency((currency == null || currency.isBlank()) ? null : currency.trim());
    }

    private List<String> normalizeHandles(List<String> mentionListOrNull, String title, String content) {
        Set<String> set = new LinkedHashSet<>();
        if (mentionListOrNull != null && !mentionListOrNull.isEmpty()) {
            set.addAll(mentionParser.normalize(mentionListOrNull));
        }
        set.addAll(mentionParser.extract(safeJoin(title, content)));

        return set.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .map(s -> s.startsWith("@") ? s.substring(1) : s)
                .map(this::safeLower)
                .filter(s -> !s.isBlank())
                .filter(s -> s.length() >= 2 && s.length() <= 30)
                .distinct()
                .toList();
    }

    private static String safeJoin(String a, String b) {
        String s1 = (a == null) ? "" : a;
        String s2 = (b == null) ? "" : b;
        return (s1 + " " + s2).trim();
    }

    private String safeLower(String s) {
        return (s == null) ? null : s.trim().toLowerCase(Locale.ROOT);
    }

    private boolean canView(Feed f, Long me) {
        User owner = f.getUser();
        if (owner.getVisibility() == User.Visibility.PUBLIC) return true;
        if (me == null) return false;
        if (Objects.equals(owner.getUserId(), me)) return true;

        boolean meFollowsOwner = followRepository.existsByFollower_UserIdAndFollowed_UserId(me, owner.getUserId());
        boolean ownerFollowsMe = followRepository.existsByFollower_UserIdAndFollowed_UserId(owner.getUserId(), me);
        return meFollowsOwner && ownerFollowsMe;
    }

    private void validateImage(MultipartFile mf) {
        if (mf.getSize() > 50 * 1024 * 1024) {
            throw new IllegalArgumentException("이미지 용량 초과(최대 50MB)");
        }
        String ct = mf.getContentType();
        if (ct == null || !ct.startsWith("image/")) {
            throw new IllegalArgumentException("이미지 파일만 업로드 가능");
        }
    }

    private record InMemoryMultipart(String filename, String contentType, byte[] bytes) implements MultipartFile {
        @Override public String getName() { return "file"; }
        @Override public String getOriginalFilename() { return filename; }
        @Override public String getContentType() { return contentType; }
        @Override public boolean isEmpty() { return bytes == null || bytes.length == 0; }
        @Override public long getSize() { return bytes.length; }
        @Override public byte[] getBytes() { return bytes; }
        @Override public java.io.InputStream getInputStream() { return new ByteArrayInputStream(bytes); }
        @Override public void transferTo(java.io.File dest) throws java.io.IOException { java.nio.file.Files.write(dest.toPath(), bytes); }
    }

    private String toLikeContainPattern(String raw) {
        if (raw == null) raw = "";
        String escaped = raw.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_").trim();
        return "%" + escaped + "%";
    }

    private static String normalize(String s) {
        return (s == null) ? "" : s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /** 커밋 직전 최신 스냅샷을 조회용 Response로 변환 */
    private FeedDTO.Response toResponseSnapshot(Feed feed) {
        Feed fresh = feedRepository.findByFeedId(feed.getFeedId())
                .orElseThrow(() -> new IllegalStateException("Feed reload failed"));

        List<String> tags = getTagsForFeed(fresh.getFeedId());
        List<FeedDTO.Mention> mentions = getMentionsForFeed(fresh.getFeedId());

        return FeedDTO.Response.fromEntity(fresh, tags, mentions);
    }

    /** uploadedMap(clientTempId → Image) 을 tempLinks로 변환 */
    private List<FeedDTO.TempLink> toTempLinks(Map<String, Image> uploadedByTempId) {
        if (uploadedByTempId == null || uploadedByTempId.isEmpty()) return List.of();
        return uploadedByTempId.entrySet().stream()
                .filter(e -> e.getKey() != null && !e.getKey().isBlank() && e.getValue() != null)
                .map(e -> FeedDTO.TempLink.builder()
                        .clientTempId(e.getKey())
                        .imageId(e.getValue().getImageId())
                        .url(e.getValue().getImageUrl())
                        .build())
                .toList();
    }

    /** 업서트 최종 DTO 래핑 */
    private FeedDTO.UpsertResponse wrapUpsert(Feed feed, Map<String, Image> uploadedByTempId) {
        return FeedDTO.UpsertResponse.builder()
                .feed(toResponseSnapshot(feed))
                .tempLinks(toTempLinks(uploadedByTempId))
                .build();
    }

    /* ================= 스냅샷 승계용 헬퍼 ================= */

    // 장소 키: providerPlaceId → 좌표(소수5자리) → 이름 정규화
    private String placeKeyOf(Place pl) {
        if (pl == null) return "";
        if (pl.getProvider() != null && notBlank(pl.getProviderPlaceId())) {
            return ("PROV:" + pl.getProvider().name() + ":" + pl.getProviderPlaceId().trim());
        }
        if (pl.getLat() != null && pl.getLng() != null) {
            return "LL:" + round5(pl.getLat()) + "," + round5(pl.getLng());
        }
        return "NAME:" + normalize(pl.getName());
    }

    private String placeKeyOf(FeedDTO.PlaceParam p) {
        if (p == null) return "";
        if (notBlank(p.getProvider()) && notBlank(p.getProviderPlaceId())) {
            try {
                Place.Provider.valueOf(p.getProvider().trim().toUpperCase(Locale.ROOT)); // 검증만
                return ("PROV:" + p.getProvider().trim().toUpperCase(Locale.ROOT) + ":" + p.getProviderPlaceId().trim());
            } catch (IllegalArgumentException ignore) { /* 좌표/이름으로 폴백 */ }
        }
        if (p.getLat() != null && p.getLng() != null) {
            return "LL:" + round5(p.getLat()) + "," + round5(p.getLng());
        }
        return "NAME:" + normalize(p.getName());
    }

    private String round5(double v) {
        return String.format(Locale.ROOT, "%.5f", v);
    }

    private static final class OldLink {
        final Long imageId;
        final FeedPlace.LinkType linkType;
        OldLink(Long imageId, FeedPlace.LinkType linkType) {
            this.imageId = imageId; this.linkType = linkType;
        }
    }
}
