// src/main/java/com/sns/backend/controller/FeedController.java
package com.sns.backend.controller;

import com.sns.backend.common.ApiResponse;
import com.sns.backend.dto.FeedDTO;
import com.sns.backend.entity.Feed;
import com.sns.backend.security.CustomUserDetails;
import com.sns.backend.service.FeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/feeds")
public class FeedController {

    private final FeedService feedService;

    // =========================================================
    // 1) 피드 생성 - JSON (텍스트/장소/해시태그/멘션)  🔸Deprecated
    //    → 서비스 create(dto, me) 는 Feed 반환
    // =========================================================
    @Deprecated
    @PreAuthorize("isAuthenticated()")
    @PostMapping(produces = MediaType.APPLICATION_JSON_VALUE,
            consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<FeedDTO.Response>> create(
            @RequestBody FeedDTO.Request dto,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        Feed created = feedService.create(dto, me);
        return ResponseEntity.ok(ApiResponse.success(toResponse(created), "피드 작성 성공", 200));
    }

    // =========================================================
    // 2) (레거시) 피드 생성 - 멀티파트(dto + images)  🔸Deprecated
    //    → 서비스 createWithImages(...) 가 UpsertResponse 반환
    // =========================================================
    @Deprecated
    @PreAuthorize("isAuthenticated()")
    @PostMapping(
            path = "/multipart",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<FeedDTO.UpsertResponse>> createWithImages(
            @RequestPart("dto") FeedDTO.Request dto,
            @RequestPart(value = "images", required = false) List<MultipartFile> images,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        FeedDTO.UpsertResponse created = feedService.createWithImages(dto, images, me);
        return ResponseEntity.ok(ApiResponse.success(created, "피드(이미지 포함) 작성 성공", 200));
    }

    // =========================================================
    // 3) 신버전: 한 방 업로드(생성) — meta + files (clientTempId 매핑)
    //    → UpsertResponse(tempLinks 포함) 반환
    // =========================================================
    @PreAuthorize("isAuthenticated()")
    @PostMapping(
            path = "/one-shot",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<FeedDTO.UpsertResponse>> createOneShot(
            @RequestPart("meta") FeedDTO.Request meta,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        FeedDTO.UpsertResponse created = feedService.createOneShotWithClientTemp(meta, files, me);
        return ResponseEntity.ok(ApiResponse.success(created, "피드(한 방 업로드) 작성 성공", 200));
    }

    // =========================================================
    // 4) 신버전: 한 방 업로드(수정) — meta + files (clientTempId 매핑)
    //     - meta.imageIdsToDelete 로 삭제 대상 전달
    //     - files 는 "새로 추가되는 이미지"만 첨부(파일명 <clientTempId>.<ext>)
    //    → UpsertResponse(tempLinks 포함) 반환
    // =========================================================
    @PreAuthorize("isAuthenticated()")
    @PutMapping(
            path = "/{feedId}/one-shot",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<FeedDTO.UpsertResponse>> updateOneShot(
            @PathVariable Long feedId,
            @RequestPart("meta") FeedDTO.Request meta,
            @RequestPart(value = "files", required = false) List<MultipartFile> files,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        FeedDTO.UpsertResponse updated = feedService.updateOneShotWithClientTemp(feedId, meta, files, me);
        return ResponseEntity.ok(ApiResponse.success(updated, "피드(한 방 업로드) 수정 성공", 200));
    }

    // =========================
    // 가시성 목록  ✅ 통계 포함 버전
    // =========================
    @GetMapping("/visible")
    public ResponseEntity<ApiResponse<List<FeedDTO.Response>>> getVisibleFeeds(
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = (principal != null) ? principal.getUserId() : null;
        List<FeedDTO.Response> result = feedService.getVisibleFeedsWithStats(me);
        return ResponseEntity.ok(ApiResponse.success(result, "피드 목록 조회 성공", 200));
    }

    // =========================
    // 단건 조회
    // =========================
    @GetMapping("/{feedId}")
    public ResponseEntity<ApiResponse<FeedDTO.Response>> get(
            @PathVariable Long feedId,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = (principal != null) ? principal.getUserId() : null;

        return feedService.get(feedId, me)
                .map(f -> ResponseEntity.ok(ApiResponse.success(toResponse(f), "조회 성공", 200)))
                .orElseGet(() -> ResponseEntity.status(404)
                        .body(ApiResponse.failure("피드를 찾을 수 없습니다.", 404)));
    }

    // =========================
    // 제목 검색  ✅ 통계 포함 버전
    // =========================
    @GetMapping("/search")
    public ResponseEntity<ApiResponse<Page<FeedDTO.Response>>> searchByTitle(
            @RequestParam("title") String title,
            Pageable pageable,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = (principal != null) ? principal.getUserId() : null;
        Page<FeedDTO.Response> mapped = feedService.searchByTitleWithStats(me, title, pageable);
        return ResponseEntity.ok(ApiResponse.success(mapped, "제목 검색 성공", 200));
    }

    // =========================
    // (레거시) 피드 수정 - JSON  🔸Deprecated
    //    → 서비스 update(feedId, dto, me) 는 Feed 반환
    // =========================
    @Deprecated
    @PreAuthorize("isAuthenticated()")
    @PutMapping(path = "/{feedId}",
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ApiResponse<FeedDTO.Response>> update(
            @PathVariable Long feedId,
            @RequestBody FeedDTO.Request dto,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        // JSON 수정은 파일을 다루지 않으므로 순수 update 사용(Feed 반환)
        Feed updated = feedService.update(feedId, dto, me);
        return ResponseEntity.ok(ApiResponse.success(toResponse(updated), "피드 수정 성공", 200));
    }

    // =========================================================
    // (레거시) 피드 수정 - 멀티파트(이미지 추가/삭제 포함)  🔸Deprecated
    //    → 서비스 updateWithImages(...) 가 UpsertResponse 반환
    // =========================================================
    @Deprecated
    @PreAuthorize("isAuthenticated()")
    @PutMapping(
            path = "/{feedId}/multipart",
            consumes = MediaType.MULTIPART_FORM_DATA_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE
    )
    public ResponseEntity<ApiResponse<FeedDTO.UpsertResponse>> updateWithImages(
            @PathVariable Long feedId,
            @RequestPart("dto") FeedDTO.Request dto,
            @RequestPart(value = "newImages", required = false) List<MultipartFile> newImages,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        FeedDTO.UpsertResponse updated = feedService.updateWithImages(feedId, dto, newImages, me);
        return ResponseEntity.ok(ApiResponse.success(updated, "수정(이미지 포함) 성공", 200));
    }

    // =========================
    // 피드 삭제
    // =========================
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{feedId}")
    public ResponseEntity<ApiResponse<Void>> delete(
            @PathVariable Long feedId,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        feedService.delete(feedId, me);
        return ResponseEntity.ok(ApiResponse.success(null, "삭제 성공", 200));
    }

    // =========================
    // 피드 내 개별 이미지 삭제
    // =========================
    @PreAuthorize("isAuthenticated()")
    @DeleteMapping("/{feedId}/images/{imageId}")
    public ResponseEntity<ApiResponse<Void>> deleteImage(
            @PathVariable Long feedId,
            @PathVariable Long imageId,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = principal.getUserId();
        feedService.deleteImage(feedId, imageId, me);
        return ResponseEntity.ok(ApiResponse.success(null, "이미지 삭제 성공", 200));
    }

    // =========================
    // 해시태그 검색
    // =========================
    @GetMapping("/hashtags/{tag}")
    public ResponseEntity<ApiResponse<List<FeedDTO.Response>>> findByHashtag(
            @PathVariable String tag,
            @AuthenticationPrincipal CustomUserDetails principal
    ) {
        Long me = (principal != null) ? principal.getUserId() : null;
        String normalized = (tag == null) ? "" : tag.replaceFirst("^#", "").toLowerCase();
        List<Feed> feeds = feedService.findFeedsByHashtag(me, normalized);
        List<FeedDTO.Response> result = feeds.stream().map(this::toResponse).toList();
        return ResponseEntity.ok(ApiResponse.success(result, "해시태그 검색 성공", 200));
    }

    // =========================
    // 내부 헬퍼: 엔티티 → 응답
    // =========================
    private FeedDTO.Response toResponse(Feed f) {
        var tags = feedService.getTagsForFeed(f.getFeedId());
        var mentions = feedService.getMentionsForFeed(f.getFeedId());
        return FeedDTO.Response.fromEntity(f, tags, mentions);
    }
}
