package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

@Entity
@Table(
        name = "image",
        indexes = {
                @Index(name = "idx_image_feed", columnList = "feed_id"),
                @Index(name = "idx_image_feed_temp", columnList = "feed_id, client_temp_id")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Image {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "image_id")
    private Long imageId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "feed_id", nullable = false)
    private Feed feed;

    /** 프런트가 멀티파트 filename 등으로 넘기는 임시 키(예: "i-1"). 사후 매칭용 */
    @Column(name = "client_temp_id", length = 64)
    private String clientTempId;

    @Column(name = "image_url", nullable = false, length = 255)
    private String imageUrl;

    /** S3 object key (URL과 별개로 보관하면 삭제/교체 용이) */
    @Column(name = "image_key", length = 300)
    private String imageKey;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
