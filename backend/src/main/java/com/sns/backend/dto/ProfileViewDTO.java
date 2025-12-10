// dto/ProfileViewDTO.java
package com.sns.backend.dto;

import java.time.LocalDateTime;
import java.util.List;
import lombok.*;

public class ProfileViewDTO {

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class UserBrief {
        private Long userId;
        private String loginId;         // 선택: 노출 원하면 유지
        private String displayName;
        private String profileImageUrl;
        private String visibility;      // "PUBLIC" | "FOLLOWERS"
    }

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class Stats {
        private long followers;   // 나를 팔로우하는 사람 수
        private long following;   // 내가 팔로우하는 사람 수
        private long feeds;       // 내가 올린 피드 수
    }

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class Viewer {
        private boolean isMe;         // 내가 본인인지
        private boolean isFollowing;  // 내가 대상 유저를 팔로우 중인지
        private boolean canViewFeeds; // 피드 열람 가능 여부(공개/팔로워/본인)
    }

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class FeedItem {
        private Long feedId;
        private List<String> imageUrls;
        private String text;
        private long likeCount;
        private long commentCount;
        private LocalDateTime createdAt;
    }

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class PageBlock<T> {
        private List<T> content;
        private int page;
        private int size;
        private long totalElements;
        private int totalPages;
        private boolean last;
    }

    @Getter @Setter @Builder @AllArgsConstructor @NoArgsConstructor
    public static class ProfilePageResponse {
        private UserBrief user;
        private Stats stats;
        private Viewer viewer;
        private PageBlock<FeedItem> feeds;
    }
}
