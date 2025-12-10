package com.sns.backend.repository;

import com.sns.backend.entity.ChatMembership;
import com.sns.backend.entity.ChatRoom;
import com.sns.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ChatMembershipRepository extends JpaRepository<ChatMembership, Long> {

    List<ChatMembership> findByUser(User user);
    List<ChatMembership> findByRoom(ChatRoom room);
    Optional<ChatMembership> findByRoomAndUser(ChatRoom room, User user);

    // ⬇️ 기존 유지
    @Modifying
    @Query("delete from ChatMembership cm where cm.room = :room")
    void deleteByRoom(@Param("room") ChatRoom room);

    // ===================== ⬇️ 여기부터 추가/수정 =====================

    /** 요청 사용자가 해당 방 멤버인지 여부 확인 (필드명: room.roomId / user.userId) */
    @Query("""
           select count(m)
           from ChatMembership m
           where m.room.roomId = :roomId and m.user.userId = :userId
           """)
    long countByRoomIdAndUserId(@Param("roomId") Long roomId,
                                @Param("userId") Long userId);

    /**
     * 방 멤버 간단 조회( userId, displayName )
     * 주의: User 필드명은 userId, displayName 이어야 합니다.
     */
    @Query("""
           select u.userId as userId, u.displayName as displayName
           from ChatMembership m
           join m.user u
           where m.room.roomId = :roomId
           order by m.joinedAt asc
           """)
    List<MemberBrief> findMemberBriefsByRoomId(@Param("roomId") Long roomId);

    @Query("""
           select u.userId
           from ChatMembership m
           join m.user u
           where m.room.roomId = :roomId
           """)
    List<Long> findUserIdsByRoomId(@Param("roomId") Long roomId);

    /** 인터페이스 기반 프로젝션 */
    interface MemberBrief {
        Long getUserId();
        String getDisplayName();
    }
}
