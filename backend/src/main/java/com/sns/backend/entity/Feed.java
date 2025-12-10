package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.BatchSize;

import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

@Entity
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Table(name = "feed")
public class Feed {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long feedId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(nullable = false, length = 100)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String content;

    private Double costAmount;
    private String costCurrency;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();

    @Builder.Default
    private LocalDateTime updatedAt = LocalDateTime.now();

    // ✅ 이미지: bag 유지 + 정렬 보장
    @OneToMany(mappedBy = "feed", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @BatchSize(size = 10)
    @OrderBy("imageId ASC")
    private List<Image> images = new ArrayList<>();

    // ✅ 장소: Set으로 유지(다중 bag fetch 회피) + 정렬 기준 부여
    @OneToMany(mappedBy = "feed", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    @BatchSize(size = 10)
    @OrderBy("seq ASC, feedPlaceId ASC")   // 정렬 기준 명시
    private Set<FeedPlace> places = new HashSet<>();

    // ✅ 해시태그
    @OneToMany(mappedBy = "feed", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<FeedHashtag> hashtags = new ArrayList<>();

    // ✅ 멘션
    @OneToMany(mappedBy = "feed", cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.LAZY)
    private List<FeedMention> mentions = new ArrayList<>();

    // ===== 편의 메서드 =====
    public void addImage(Image image) {
        images.add(image);
        image.setFeed(this);
    }

    public void addPlace(FeedPlace feedPlace) {
        places.add(feedPlace);
        feedPlace.setFeed(this);
    }

    public void removePlace(FeedPlace feedPlace) {
        places.remove(feedPlace);
        feedPlace.setFeed(null);
    }

    public void addHashtag(FeedHashtag feedHashtag) {
        hashtags.add(feedHashtag);
        feedHashtag.setFeed(this);
    }

    public void addMention(FeedMention feedMention) {
        mentions.add(feedMention);
        feedMention.setFeed(this);
    }

    @PrePersist
    public void prePersist() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = this.createdAt;
    }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    // ====== 🔹 DTO/서비스 호환용 읽기 전용 메서드 ======
    /**
     * DTO에서 기대하는 이름(getFeedPlaces)으로, 정렬된 List로 반환.
     * 내부 컬렉션은 Set이라도, 외부에는 순서 보장 리스트로 제공.
     */
    public List<FeedPlace> getFeedPlaces() {
        if (places == null || places.isEmpty()) return Collections.emptyList();
        // @OrderBy가 있어도, 안전하게 한 번 더 정렬해서 반환
        return places.stream()
                .sorted(Comparator
                        .comparing((FeedPlace fp) -> Optional.ofNullable(fp.getSeq()).orElse(0))
                        .thenComparing(FeedPlace::getFeedPlaceId, Comparator.nullsLast(Long::compareTo)))
                .collect(Collectors.toUnmodifiableList());
    }
}
