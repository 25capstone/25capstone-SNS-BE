package com.sns.backend.service;

import com.sns.backend.dto.FeedLikeDTO;
import com.sns.backend.entity.Feed;
import com.sns.backend.entity.FeedLike;
import com.sns.backend.entity.User;
import com.sns.backend.repository.FeedLikeRepository;
import com.sns.backend.repository.FeedRepository;
import com.sns.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import static com.sns.backend.util.TxUtils.afterCommit; // ★ 커밋 후 실행 유틸

@Service
@RequiredArgsConstructor
public class FeedLikeService {

    private final FeedLikeRepository feedLikeRepository;
    private final FeedRepository feedRepository;
    private final UserRepository userRepository;

    // ★ 알림 서비스 주입
    private final NotificationService notificationService;

    @Transactional
    public FeedLikeDTO like(Long userId, Long feedId) {
        Feed feed = feedRepository.findById(feedId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 피드입니다: " + feedId));

        // 이미 좋아요면 멱등 응답(알림 X)
        if (feedLikeRepository.existsByFeed_FeedIdAndUser_UserId(feedId, userId)) {
            long count = feedLikeRepository.countByFeed_FeedId(feedId);
            return FeedLikeDTO.builder()
                    .feedId(feedId)
                    .liked(true)
                    .likeCount(count)
                    .build();
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("존재하지 않는 사용자입니다: " + userId));

        FeedLike like = FeedLike.builder()
                .feed(feed)
                .user(user)
                .build();

        // 저장
        FeedLike saved = feedLikeRepository.save(like);

        // ★ 커밋 후: 피드 소유자에게 '좋아요' 알림
        afterCommit(() -> {
            try {
                Long feedOwnerId = feed.getUser().getUserId();
                notificationService.notifyFeedLiked(
                        feedOwnerId,                // 피드 소유자
                        userId,                     // 누른 사람
                        user.getDisplayName(),      // 누른 사람 이름
                        saved.getLikeId(),      // 좋아요 PK (엔티티 게터명에 맞춰 주세요)
                        feedId
                );
            } catch (Exception e) {
                // 푸시 실패는 비즈니스 실패로 보지 않음
            }
        });

        long count = feedLikeRepository.countByFeed_FeedId(feedId);
        return FeedLikeDTO.builder()
                .feedId(feedId)
                .liked(true)
                .likeCount(count)
                .build();
    }

    @Transactional
    public FeedLikeDTO unlike(Long userId, Long feedId) {
        // 없으면 멱등 처리(알림 없음)
        feedLikeRepository.deleteByFeed_FeedIdAndUser_UserId(feedId, userId);
        long count = feedLikeRepository.countByFeed_FeedId(feedId);
        return FeedLikeDTO.builder()
                .feedId(feedId)
                .liked(false)
                .likeCount(count)
                .build();
    }

    @Transactional(readOnly = true)
    public FeedLikeDTO getStatus(Long userId, Long feedId) {
        boolean liked = feedLikeRepository.existsByFeed_FeedIdAndUser_UserId(feedId, userId);
        long count = feedLikeRepository.countByFeed_FeedId(feedId);
        return FeedLikeDTO.builder()
                .feedId(feedId)
                .liked(liked)
                .likeCount(count)
                .build();
    }
}
