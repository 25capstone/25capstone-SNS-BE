package com.sns.backend.dto;

import com.sns.backend.entity.User;
import lombok.Builder;
import lombok.Getter;

public class UserDTO {

    @Getter
    @Builder
    public static class SearchItem {
        private final Long userId;
        private final String loginId;
        private final String displayName;
        private final String profileImageUrl;

        public static SearchItem fromEntity(User u) {
            return SearchItem.builder()
                    .userId(u.getUserId())
                    .loginId(u.getLoginId())
                    .displayName(u.getDisplayName())
                    .profileImageUrl(u.getProfileImageUrl())
                    .build();
        }
    }
}
