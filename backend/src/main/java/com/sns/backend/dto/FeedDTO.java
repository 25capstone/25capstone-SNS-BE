// com.sns.backend.dto.FeedDTO
package com.sns.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sns.backend.entity.Feed;
import com.sns.backend.entity.FeedPlace;
import com.sns.backend.entity.Image;
import com.sns.backend.entity.Place;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

public class FeedDTO {

    // ─────────────────────────────────────────────────────────────────────────
    // Request
    // ─────────────────────────────────────────────────────────────────────────
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class Request {
        // 기본
        private String title;
        private String content;
        private Long routeId;
        private List<String> hashtags;
        private List<String> mentions;

        // 비용
        private BigDecimal costAmount;
        private String costCurrency;

        // 이미지(선택)
        private List<String> imageUrls;
        private List<Long> imageIdsToDelete;

        // 업서트 시 프런트가 보내는 임시키 목록(파일명과 일치)
        private List<ImageMeta> images;

        // 장소(다건)
        private List<PlaceParam> places;

        // 단건 편의
        private Double lat;
        private Double lng;
        private String placeName;
        private String address;
        private String provider;
        private String providerPlaceId;
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class ImageMeta {
        private String clientTempId;     // 예: "p-1" / "i-2"
    }

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PlaceParam {
        private Double lat;
        private Double lng;
        private String name;
        private String address;
        private String provider;
        private String providerPlaceId;

        /** 프런트 정렬/사후매칭용 임시키 */
        private Long imageId;
        private String clientTempId;

        /** 프런트 지정 순서(0..n) */
        private Integer seq;

        /** 기존 이미지와 연결 시 사용 */
        private String linkType;
        private Boolean manual;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Response (공용 조회용)
    //  - clientTempId는 포함하지 않거나 null 로 유지 → @JsonInclude 로 자동 생략
    // ─────────────────────────────────────────────────────────────────────────
    @Getter
    @Setter // 통계 필드 세터용
    @Builder
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Response {
        private final Long feedId;
        private final String title;
        private final String content;
        private final Long authorId;
        private String authorNickname;
        private String authorProfileUrl;
        private final LocalDateTime createdAt;
        private final LocalDateTime updatedAt;
        private final List<String> hashtags;
        private final List<Mention> mentions;
        private final List<ImageItem> images;
        private final Integer imageCount;
        private final List<PlaceItem> places;
        private final Integer placeCount;
        private final Double costAmount;
        private final String costCurrency;

        // 통계
        private long likeCount;
        private boolean likedByMe;
        private long commentCount;

        public static Response fromEntity(Feed f, List<String> tags, List<Mention> ment) {
            // 이미지: imageId 기준 중복 제거
            List<ImageItem> imageItems =
                    (f.getImages() == null ? Collections.<ImageItem>emptyList()
                            : f.getImages().stream()
                            .filter(Objects::nonNull)
                            .collect(Collectors.collectingAndThen(
                                    Collectors.toMap(
                                            Image::getImageId,
                                            img -> ImageItem.builder()
                                                    .imageId(img.getImageId())
                                                    .url(img.getImageUrl())
                                                    // ★ 조회용에서는 clientTempId 미포함(null)
                                                    .build(),
                                            (a, b) -> a,
                                            LinkedHashMap::new
                                    ),
                                    m -> new ArrayList<>(m.values())
                            )));

            // 장소: feedPlaceId 기준 중복 제거 + seq 정렬
            List<PlaceItem> placeItems =
                    (f.getFeedPlaces() == null ? Collections.<PlaceItem>emptyList()
                            : f.getFeedPlaces().stream()
                            .filter(Objects::nonNull)
                            .sorted(Comparator.comparing(fp -> Optional.ofNullable(fp.getSeq()).orElse(0)))
                            .collect(Collectors.collectingAndThen(
                                    Collectors.toMap(
                                            FeedPlace::getFeedPlaceId,
                                            FeedDTO::toPlaceItemNoTemp, // ★ 조회용: tempId 미포함
                                            (a, b) -> a,
                                            LinkedHashMap::new
                                    ),
                                    m -> new ArrayList<>(m.values())
                            )));

            return Response.builder()
                    .feedId(f.getFeedId())
                    .title(f.getTitle())
                    .content(f.getContent())
                    .authorId(f.getUser().getUserId())
                    .authorNickname(f.getUser().getDisplayName())
                    .authorProfileUrl(f.getUser().getProfileImageUrl())
                    .createdAt(f.getCreatedAt())
                    .updatedAt(f.getUpdatedAt())
                    .hashtags(tags == null ? Collections.emptyList() : tags)
                    .mentions(ment == null ? Collections.emptyList() : ment)
                    .images(imageItems)
                    .imageCount(imageItems.size())
                    .places(placeItems)
                    .placeCount(placeItems.size())
                    .costAmount(f.getCostAmount())
                    .costCurrency(f.getCostCurrency())
                    .build();
        }

        public static Response fromEntity(Feed f,
                                          List<String> tags,
                                          List<Mention> ment,
                                          long likeCount,
                                          boolean likedByMe,
                                          long commentCount) {
            Response r = fromEntity(f, tags, ment);
            r.likeCount = likeCount;
            r.likedByMe = likedByMe;
            r.commentCount = commentCount;
            return r;
        }

        public Response withStats(long likeCount, boolean likedByMe, long commentCount) {
            this.likeCount = likeCount;
            this.likedByMe = likedByMe;
            this.commentCount = commentCount;
            return this;
        }
    }

    // 조회용 이미지/장소 아이템 (clientTempId 미포함)
    @Getter @Builder @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class ImageItem {
        private final Long imageId;
        private final String url;
        // ★ clientTempId 제거(또는 항상 null로 유지)
    }

    @Getter @Builder @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class PlaceItem {
        private final Long feedPlaceId;
        private final Integer seq;
        private final Long placeId;
        private final String name;
        private final String address;
        private final Double lat;
        private final Double lng;
        private final String provider;
        private final String providerPlaceId;
        private final Long imageId;      // 매핑된 대표 이미지
        private final Boolean manual;
        // ★ clientTempId 제거(또는 항상 null로 유지)
    }

    private static PlaceItem toPlaceItemNoTemp(FeedPlace fp) {
        Place p = fp.getPlace();
        return PlaceItem.builder()
                .feedPlaceId(fp.getFeedPlaceId())
                .seq(Optional.ofNullable(fp.getSeq()).orElse(0))
                .placeId(p == null ? null : p.getPlaceId())
                .name(p == null ? null : p.getName())
                .address(p == null ? null : p.getAddress())
                .lat(p == null ? null : p.getLat())
                .lng(p == null ? null : p.getLng())
                .provider(p == null || p.getProvider() == null ? null : p.getProvider().name())
                .providerPlaceId(p == null ? null : p.getProviderPlaceId())
                .imageId(fp.getImage() == null ? null : fp.getImage().getImageId())
                .manual(fp.isManual())
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 응답: 업서트(생성/수정) 전용 래퍼
    //  - 이번 요청에서 매핑된 임시키(clientTempId) ↔ 저장된 이미지의 매핑표만 별도 제공
    // ─────────────────────────────────────────────────────────────────────────

    /** 업서트 시 프런트 동기화용 매핑표 */
    @Getter @Builder @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class TempLink {
        private final String clientTempId; // 예: "p-1"
        private final Long imageId;        // 매핑된 영구키
        private final String url;          // 저장된 이미지 URL
    }

    /** POST/PUT 전용 응답 래퍼 */
    @Getter @Builder @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class UpsertResponse {
        private final Response feed;           // 저장 후 최신 Feed 스냅샷(조회용)
        private final List<TempLink> tempLinks; // 이번 요청에서만 유효한 매핑표
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Mentions (변경 없음)
    // ─────────────────────────────────────────────────────────────────────────
    @Getter @Builder
    public static class Mention {
        private final Long userId;
        private final String loginId;
        private final String displayName;
    }
}
