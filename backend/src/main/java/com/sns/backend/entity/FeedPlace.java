package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * 장소-이미지 사후매칭을 위해 clientTempId를 보유.
 * 업로드 직후엔 image=null, clientTempId만 채워두고
 * 이미지 저장 후 같은 clientTempId로 image를 찾아 매핑합니다.
 */
@Entity
@Getter @Setter
@NoArgsConstructor @AllArgsConstructor @Builder
@Table(name = "feed_place",
        indexes = {
                @Index(name = "idx_feed_place_feed_seq", columnList = "feed_id, seq"),
                @Index(name = "idx_feed_place_temp", columnList = "feed_id, client_temp_id")
        },
        uniqueConstraints = {
                @UniqueConstraint(name = "uq_feed_place_seq", columnNames = {"feed_id", "seq"})
        })
public class FeedPlace {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "feed_place_id")
    private Long feedPlaceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "feed_id", nullable = false)
    private Feed feed;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "place_id", nullable = false)
    private Place place;

    /** 사후 매칭될 대표 이미지(초기엔 null) */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "image_id")
    private Image image;

    /** 업로드 시 프런트가 부여하는 임시키(예: "p-1"). 이미지와 같은 값으로 매칭 */
    @Column(name = "client_temp_id", length = 64)
    private String clientTempId;

    /** 노출/순회 순서(0..n). 프런트 드래그로 재배정 */
    @Column(name = "seq", nullable = false)
    @Builder.Default
    private Integer seq = 0;

    public enum LinkType { AUTO_STRICT, AUTO_LOOSE, MANUAL }

    @Enumerated(EnumType.STRING)
    @Column(name = "link_type", nullable = false, length = 20)
    private LinkType linkType = LinkType.AUTO_STRICT;

    @Column(name = "is_manual", nullable = false)
    private boolean isManual = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    public void prePersist() {
        if (seq == null) seq = 0;
        // 호환: linkType으로 isManual을 동기화
        this.isManual = (this.linkType == LinkType.MANUAL);
    }
}
