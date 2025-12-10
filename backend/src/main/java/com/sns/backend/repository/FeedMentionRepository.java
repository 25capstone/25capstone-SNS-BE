package com.sns.backend.repository;

import com.sns.backend.entity.FeedMention;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FeedMentionRepository extends JpaRepository<FeedMention, Long> {

    /** 한 피드에 달린 멘션 전부 조회 (user까지 즉시 로딩) */
    @EntityGraph(attributePaths = {"user"})
    List<FeedMention> findAllByFeed_FeedId(Long feedId);

    /** 피드의 멘션 전량 삭제 (수정 쿼리이므로 @Modifying 필수) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from FeedMention fm where fm.feed.feedId = :feedId")
    void deleteByFeed_FeedId(@Param("feedId") Long feedId);
}
