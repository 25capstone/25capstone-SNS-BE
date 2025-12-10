// service/ProfileViewService.java
package com.sns.backend.service;

import com.sns.backend.dto.ProfileViewDTO;
import com.sns.backend.entity.Feed;
import com.sns.backend.entity.User;
import com.sns.backend.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ProfileViewService {

    private final UserRepository userRepository;
    private final FollowRepository followRepository;
    private final FeedRepository feedRepository;
    private final FeedLikeRepository feedLikeRepository;
    private final CommentRepository commentRepository;
    private final ImageRepository ImageRepository;

    @Transactional(readOnly = true)
    public ProfileViewDTO.ProfilePageResponse buildProfilePageByUserId(
            Long targetUserId, Long viewerId, Pageable pageable) {

        User user = userRepository.findById(targetUserId)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        boolean isMe = (viewerId != null && viewerId.equals(user.getUserId()));
        boolean isFollowing = (viewerId != null)
                && followRepository.existsByFollower_UserIdAndFollowed_UserId(viewerId, user.getUserId());

        boolean canViewFeeds =
                user.getVisibility() == User.Visibility.PUBLIC || isMe || isFollowing;

        long followerCount = followRepository.countByFollower_UserId(user.getUserId());
        long followingCount = followRepository.countByFollowed_UserId(user.getUserId());
        long feedCount = feedRepository.countByUser_UserId(user.getUserId());

        Page<Feed> feedPage = canViewFeeds
                ? feedRepository.findByUser_UserId(user.getUserId(), pageable)
                : Page.empty(pageable);

        // 성능 최적화 포인트: 아래 카운트/이미지 조회는 배치로 합치는 것을 권장(N+1 회피)
        var feedItems = feedPage.getContent().stream().map(f -> {
            long likeCnt = feedLikeRepository.countByFeed_FeedId(f.getFeedId());
            long cmtCnt  = commentRepository.countByFeed_FeedId(f.getFeedId());
            var images   = ImageRepository.findUrlsByFeedId(f.getFeedId());
            return ProfileViewDTO.FeedItem.builder()
                    .feedId(f.getFeedId())
                    .imageUrls(images)
                    .text(f.getContent())
                    .likeCount(likeCnt)
                    .commentCount(cmtCnt)
                    .createdAt(f.getCreatedAt())
                    .build();
        }).collect(Collectors.toList());

        return ProfileViewDTO.ProfilePageResponse.builder()
                .user(ProfileViewDTO.UserBrief.builder()
                        .userId(user.getUserId())
                        .loginId(user.getLoginId()) // 원하면 빼도 됨
                        .displayName(user.getDisplayName())
                        .profileImageUrl(user.getProfileImageUrl())
                        .visibility(user.getVisibility().name())
                        .build())
                .stats(ProfileViewDTO.Stats.builder()
                        .followers(followerCount)
                        .following(followingCount)
                        .feeds(feedCount)
                        .build())
                .viewer(ProfileViewDTO.Viewer.builder()
                        .isMe(isMe)
                        .isFollowing(isFollowing)
                        .canViewFeeds(canViewFeeds)
                        .build())
                .feeds(ProfileViewDTO.PageBlock.<ProfileViewDTO.FeedItem>builder()
                        .content(feedItems)
                        .page(feedPage.getNumber())
                        .size(feedPage.getSize())
                        .totalElements(feedPage.getTotalElements())
                        .totalPages(feedPage.getTotalPages())
                        .last(feedPage.isLast())
                        .build())
                .build();
    }
}

