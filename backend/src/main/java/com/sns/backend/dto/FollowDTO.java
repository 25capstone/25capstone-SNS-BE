package com.sns.backend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class FollowDTO {

    // 기본 키
    private Long followId;                 // follow_id

    // 팔로워(나)
    private Long followerId;               // follower_id
    private String followerDisplayName;    // 팔로워 닉네임
    private String followerProfileImageUrl;// 팔로워 프로필 이미지 URL

    // 팔로잉(상대)
    private Long followedId;               // followed_id (following_id)
    private String followedDisplayName;    // 팔로잉 닉네임
    private String followedProfileImageUrl;// 팔로잉 프로필 이미지 URL

    // 메타
    private LocalDateTime createdAt;       // created_at

    // 편의 팩토리
    public static FollowDTO of(
//            Long followId,
//            Long followerId, String followerDisplayname, String followerProfileImageUrl,
            Long followedId, String followedDisplayname, String followedProfileImageUrl,
            LocalDateTime createdAt
    ) {
        return FollowDTO.builder()
//                .followId(followId)
//                .followerId(followerId)
//                .followerDisplayName(followerDisplayname)
//                .followerProfileImageUrl(followerProfileImageUrl)
                .followedId(followedId)
                .followedDisplayName(followedDisplayname)
                .followedProfileImageUrl(followedProfileImageUrl)
                .createdAt(createdAt)
                .build();
    }
}
