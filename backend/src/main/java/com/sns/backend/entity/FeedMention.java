// com.sns.backend.entity.FeedMention
package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "feed_mention",
        uniqueConstraints = @UniqueConstraint(name = "uniq_feed_user_mention", columnNames = {"feed_id", "user_id"})
)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class FeedMention {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "feed_mention_id")
    private Long feedMentionId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "feed_id", nullable = false, foreignKey = @ForeignKey(name = "feed_mention_ibfk_1"))
    private Feed feed;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, foreignKey = @ForeignKey(name = "feed_mention_ibfk_2"))
    private User user;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist void prePersist() { if (createdAt == null) createdAt = LocalDateTime.now(); }
}
