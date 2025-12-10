// src/main/java/com/sns/backend/repository/ChatRoomRepository.java
package com.sns.backend.repository;

import com.sns.backend.entity.ChatRoom;
import com.sns.backend.entity.ChatRoom.RoomType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.Set;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    // ✅ DM: 멤버가 정확히 두 명이고 그 둘이 (a,b)와 일치
    @Query("""
        select r from ChatRoom r
        where r.type = :dmType
          and (select count(distinct m.user.userId)
               from com.sns.backend.entity.ChatMembership m
               where m.room = r and m.user.userId in (:a, :b)) = 2
          and (select count(m)
               from com.sns.backend.entity.ChatMembership m
               where m.room = r) = 2
    """)
    Optional<ChatRoom> findExistingDm(@Param("a") Long a,
                                      @Param("b") Long b,
                                      @Param("dmType") RoomType dmType);

    // ✅ GROUP: 총원 == 교집합 == 요청 사이즈 → 정확히 같은 멤버셋
    @Query("""
        select r from ChatRoom r
        where r.type = :groupType
          and (select count(distinct m.user.userId)
               from com.sns.backend.entity.ChatMembership m
               where m.room = r) = :size
          and (select count(distinct m.user.userId)
               from com.sns.backend.entity.ChatMembership m
               where m.room = r and m.user.userId in :memberIds) = :size
    """)
    Optional<ChatRoom> findExistingGroupExact(@Param("memberIds") Set<Long> memberIds,
                                              @Param("size") long size,
                                              @Param("groupType") RoomType groupType);
}
