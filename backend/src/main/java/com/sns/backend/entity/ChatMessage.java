// src/main/java/com/sns/backend/entity/ChatMessage.java
package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
@Entity
@Table(name = "chat_message",
        indexes = {
                @Index(name = "idx_room_created_at", columnList = "room_id, created_at")
        })
public class ChatMessage {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "message_id")
    private Long messageId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id")
    private ChatRoom room;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_id")
    private User sender;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private MessageType type; // TEXT, IMAGE, SYSTEM

    @Column(columnDefinition = "TEXT")
    private String content;   // TEXT면 본문, IMAGE면 이미지 URL

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public enum MessageType { TEXT, IMAGE, SYSTEM }

    @PrePersist
    void onCreate() { if (createdAt == null) createdAt = LocalDateTime.now(); }
}
