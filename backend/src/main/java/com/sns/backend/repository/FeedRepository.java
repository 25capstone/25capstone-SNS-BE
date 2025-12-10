package com.sns.backend.repository;

import com.sns.backend.entity.Feed;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FeedRepository extends JpaRepository<Feed, Long> {

    long countByUser_UserId(Long userId);
    Page<Feed> findByUser_UserId(Long userId, Pageable pageable);

    /** 단건 상세 조회: user, images, places(+place) 즉시 로딩 */
    @EntityGraph(attributePaths = { "user", "images", "places", "places.place" })
    Optional<Feed> findByFeedId(Long feedId);

    /** 내가 볼 수 있는(가시성) 피드 목록 */
    @EntityGraph(attributePaths = { "user", "images", "places", "places.place" })
    @Query("""
    SELECT f FROM Feed f
    WHERE
        f.user.visibility = 'PUBLIC'
        OR f.user.userId = :currentUserId
        OR (
            f.user.visibility = 'FOLLOWERS'
            AND EXISTS (
                SELECT 1 FROM Follow fl1
                WHERE fl1.follower.userId = :currentUserId
                  AND fl1.followed.userId = f.user.userId
            )
            AND EXISTS (
                SELECT 1 FROM Follow fl2
                WHERE fl2.follower.userId = f.user.userId
                  AND fl2.followed.userId = :currentUserId
            )
        )
    ORDER BY f.createdAt DESC
    """)
    List<Feed> findVisibleFeeds(@Param("currentUserId") Long currentUserId);

    /** 해시태그 검색 (맞팔 가시성 포함) */
    @EntityGraph(attributePaths = { "user", "images", "places", "places.place" })
    @Query("""
    SELECT DISTINCT f FROM Feed f
    JOIN com.sns.backend.entity.FeedHashtag fh ON fh.feed = f
    JOIN fh.hashtag h
    WHERE LOWER(h.tag) = LOWER(:tag)
      AND (
           f.user.visibility = 'PUBLIC'
        OR f.user.userId = :me
        OR (
             f.user.visibility = 'FOLLOWERS'
             AND EXISTS (SELECT 1 FROM Follow a WHERE a.follower.userId = :me AND a.followed.userId = f.user.userId)
             AND EXISTS (SELECT 1 FROM Follow b WHERE b.follower.userId = f.user.userId AND b.followed.userId = :me)
        )
      )
    ORDER BY f.createdAt DESC
    """)
    List<Feed> findVisibleFeedsByHashtag(@Param("me") Long me,
                                         @Param("tag") String tag);

    /** 제목 검색 (페이지) */
    @EntityGraph(attributePaths = { "user", "images", "places", "places.place" })
    @Query("""
    SELECT DISTINCT f FROM Feed f
    WHERE
      (
        f.user.visibility = 'PUBLIC'
        OR f.user.userId = :me
        OR (
          f.user.visibility = 'FOLLOWERS'
          AND EXISTS (SELECT 1 FROM Follow a WHERE a.follower.userId = :me AND a.followed.userId = f.user.userId)
          AND EXISTS (SELECT 1 FROM Follow b WHERE b.follower.userId = f.user.userId AND b.followed.userId = :me)
        )
      )
      AND LOWER(f.title) LIKE LOWER(:pattern) ESCAPE '\\'
    ORDER BY f.createdAt DESC
    """)
    Page<Feed> findVisibleFeedsByTitleLike(
            @Param("me") Long me,
            @Param("pattern") String pattern,
            Pageable pageable
    );

    @Query("""
    select f from Feed f
    left join fetch f.images
    where f.feedId = :id
    """)
    Optional<Feed> findByIdWithImages(@Param("id") Long id);
}
