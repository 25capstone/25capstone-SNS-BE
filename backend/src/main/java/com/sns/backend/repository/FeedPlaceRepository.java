// src/main/java/com/sns/backend/repository/FeedPlaceRepository.java
package com.sns.backend.repository;

import com.sns.backend.entity.FeedPlace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface FeedPlaceRepository extends JpaRepository<FeedPlace, Long> {

    /** 피드의 장소 연결 전량 삭제 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("delete from FeedPlace fp where fp.feed.feedId = :feedId")
    void deleteByFeed_FeedId(@Param("feedId") Long feedId);

    /** ✅ 이미지가 연결된 FeedPlace 행 삭제 (권장) */
    @Modifying(clearAutomatically = false, flushAutomatically = true)
    @Query("delete from FeedPlace fp where fp.feed.feedId = :feedId and fp.image.imageId = :imageId")
    void deleteByFeedIdAndImageId(@Param("feedId") Long feedId, @Param("imageId") Long imageId);

    @Modifying
    @Query("delete from FeedPlace fp " +
            "where fp.feed.feedId = :feedId and fp.image is null and fp.isManual = false")
    void deleteOrphanAutoPlaces(@Param("feedId") Long feedId);

    /** (보조) 특정 이미지와 연결된 모든 FeedPlace 삭제 */
    @Modifying(clearAutomatically = false, flushAutomatically = true)
    @Query("delete from FeedPlace fp where fp.image.imageId = :imageId")
    void deleteByImageId(@Param("imageId") Long imageId);

    /** 현재 최대 seq (없으면 -1) */
    @Query("select coalesce(max(fp.seq), -1) from FeedPlace fp where fp.feed.feedId = :feedId")
    Integer findMaxSeqByFeedId(@Param("feedId") Long feedId);

    List<FeedPlace> findByFeed_FeedId(Long feedId);

    List<FeedPlace> findAllByFeed_FeedIdAndImage_ImageId(Long feedId, Long imageId);

    @Query("""
    select fp from FeedPlace fp
      join fetch fp.place pl
      left join fetch fp.image img
     where fp.feed.feedId = :feedId
    """)
    List<FeedPlace> findAllByFeed_FeedIdWithPlaceAndImage(Long feedId);
}
