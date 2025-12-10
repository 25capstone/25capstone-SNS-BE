package com.sns.backend.repository;

import com.sns.backend.entity.ChatMessage;
import com.sns.backend.entity.ChatRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    Page<ChatMessage> findByRoomOrderByCreatedAtDesc(ChatRoom room, Pageable pageable);

    // ⬇️ 추가: 방 기준 전체 메시지 삭제
    @Modifying
    @Query("delete from ChatMessage m where m.room = :room")
    void deleteByRoom(@Param("room") ChatRoom room);
}