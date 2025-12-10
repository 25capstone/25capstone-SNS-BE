package com.sns.backend.repository;

import com.sns.backend.entity.FeedHashtag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FeedHashtagRepository extends JpaRepository<FeedHashtag, Long> {

    List<FeedHashtag> findAllByFeed_FeedId(Long feedId);

    /** 피드의 해시태그 연결 전량 삭제 (즉시 flush + 1차캐시 clear) */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from FeedHashtag fh where fh.feed.feedId = :feedId")
    void deleteByFeed_FeedId(@Param("feedId") Long feedId);

    /** 중복 삽입 사전 차단용 */
    boolean existsByFeed_FeedIdAndHashtag_HashtagId(Long feedId, Long hashtagId);
}
