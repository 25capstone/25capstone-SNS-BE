package com.sns.backend.repository;

import com.sns.backend.entity.Image;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ImageRepository extends JpaRepository<Image, Long> {

    @Query("select i.imageUrl from Image i where i.feed.feedId = :feedId")
    List<String> findUrlsByFeedId(@Param("feedId") Long feedId);

    // 👉 명확한 네이밍(관례)
    List<Image> findAllByFeed_FeedId(Long feedId);

    // (호환) 필요 없으면 제거 가능
    List<Image> findByFeed_FeedId(Long feedId);

    Optional<Image> findByImageIdAndFeed_FeedId(Long imageId, Long feedId);

    List<Image> findAllByFeed_FeedIdAndImageIdIn(Long feedId, Collection<Long> imageIds);

    boolean existsByImageIdAndFeed_FeedId(Long imageId, Long feedId);

    void deleteByFeed_FeedIdAndImageIdIn(Long feedId, Collection<Long> imageIds);

    // ====== ⬇️ 중복 방지용 추가 메서드들 ⬇️ ======

    /** 같은 피드 내 같은 S3 key 가 이미 존재하는지 (key가 있을 때 우선 사용) */
    boolean existsByFeed_FeedIdAndImageKey(Long feedId, String imageKey);

    /** 같은 피드 내 같은 URL 이 이미 존재하는지 (key가 null 이거나 프리사인드/외부 URL일 때 사용) */
    boolean existsByFeed_FeedIdAndImageUrl(Long feedId, String imageUrl);

    // (선택) 여러 URL 한 번에 중복 체크가 필요하면
    @Query("""
           select i.imageUrl
           from Image i
           where i.feed.feedId = :feedId
             and i.imageUrl in :urls
           """)
    List<String> findExistingUrls(@Param("feedId") Long feedId, @Param("urls") Collection<String> urls);
}
