package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

@Getter
@Setter
@Entity
@Table(
        name = "fcm_device_token",
        uniqueConstraints = @UniqueConstraint(name = "uk_fcm_token", columnNames = "token"),
        indexes = @Index(name = "idx_fcm_user", columnList = "user_id")
)
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FcmDeviceToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "fcm_token_id")
    private Long id;

    /** FK: users.user_id */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "user_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_fcm_user")
    )
    @OnDelete(action = OnDeleteAction.CASCADE) // 사용자 삭제 시 토큰 자동 삭제 (Hibernate DDL 사용 시)
    private User user;

    @Column(nullable = false, length = 255)
    private String token;              // FCM registration token (unique)

    @Column(nullable = false, length = 20)
    private String platform;           // ANDROID / IOS / WEB

    @Column(length = 20)
    private String appVersion;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist
    public void prePersist() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    public void preUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
