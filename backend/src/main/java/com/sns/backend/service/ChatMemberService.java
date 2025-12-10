package com.sns.backend.service;

import com.sns.backend.dto.ChatDTO;
import com.sns.backend.repository.ChatMembershipRepository;
import com.sns.backend.repository.ChatMembershipRepository.MemberBrief;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ChatMemberService {

    private final ChatMembershipRepository membershipRepository;

    /**
     * 방 멤버 목록을 반환합니다.
     * - 요청자가 방 멤버가 아니면 빈 목록 반환
     * - User의 displayName만 사용(존재하지 않는 게터 호출 없음)
     */
    public List<ChatDTO.MemberResponse> listMembers(Long roomId, Long requesterId) {
        if (roomId == null || roomId <= 0 || requesterId == null || requesterId <= 0) {
            return Collections.emptyList();
        }

        long cnt = membershipRepository.countByRoomIdAndUserId(roomId, requesterId);
        if (cnt == 0L) {
            // 비멤버 → 프론트는 괄호 생략
            return Collections.emptyList();
        }

        List<MemberBrief> rows = membershipRepository.findMemberBriefsByRoomId(roomId);
        List<ChatDTO.MemberResponse> out = new ArrayList<>(rows.size());

        for (MemberBrief r : rows) {
            ChatDTO.MemberResponse dto = new ChatDTO.MemberResponse();
            dto.setUserId(r.getUserId());
            dto.setDisplayName(safe(r.getDisplayName()));
            // 선택 필드(프로젝트에 없을 수 있음)
            dto.setUsername(null);
            dto.setProfileImage(null);
            out.add(dto);
        }
        return out;
    }

    private static String safe(String s) { return (s == null) ? "" : s.trim(); }

    /** 컨트롤러에서 공용 타임스탬프가 필요할 수 있어 유지 */
    public static String nowIso() { return OffsetDateTime.now().toString(); }
}
