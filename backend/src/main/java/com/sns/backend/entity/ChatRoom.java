// src/main/java/com/sns/backend/entity/ChatRoom.java
package com.sns.backend.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter @Setter
@NoArgsConstructor @AllArgsConstructor
@Builder
@Entity
@Table(name = "chat_room")
public class ChatRoom {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "room_id")
    private Long roomId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private RoomType type;

    @Column(name = "title", length = 100)
    private String title; // 그룹방 제목 (DM이면 null 가능)

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public enum RoomType { DM, GROUP }

    @PrePersist
    void onCreate() { if (createdAt == null) createdAt = LocalDateTime.now(); }
}
