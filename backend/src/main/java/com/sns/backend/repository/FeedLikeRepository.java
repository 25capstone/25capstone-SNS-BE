package com.sns.backend.repository;

import com.sns.backend.entity.FeedLike;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FeedLikeRepository extends JpaRepository<FeedLike, Long> {

    // ====== 기존 단건/편의 메서드 (유지) ======
    boolean existsByFeed_FeedIdAndUser_UserId(Long feedId, Long userId);
    Optional<FeedLike> findByFeed_FeedIdAndUser_UserId(Long feedId, Long userId);
    long countByFeed_FeedId(Long feedId);
    void deleteByFeed_FeedIdAndUser_UserId(Long feedId, Long userId);

    // ====== 배치 집계 메서드 (추가) ======

    /**
     * feedIds 묶음에 대해 좋아요 수를 한 번에 집계
     * 반환: [0]=feedId(Long), [1]=count(Long)
     */
    @Query("""
           select fl.feed.feedId, count(fl)
           from FeedLike fl
           where fl.feed.feedId in :feedIds
           group by fl.feed.feedId
           """)
    List<Object[]> countByFeedIds(@Param("feedIds") List<Long> feedIds);

    /**
     * 현재 사용자(userId)가 좋아요를 누른 피드들의 ID 목록 (IN 절로 한 번에)
     */
    @Query("""
           select distinct fl.feed.feedId
           from FeedLike fl
           where fl.feed.feedId in :feedIds
             and fl.user.userId = :userId
           """)
    List<Long> findLikedFeedIdsByUser(@Param("feedIds") List<Long> feedIds,
                                      @Param("userId") Long userId);
}
