package com.sns.backend.service;

import com.sns.backend.dto.FollowDTO;
import com.sns.backend.dto.FollowRequestDTO;
import com.sns.backend.entity.Follow;
import com.sns.backend.entity.FollowRequest;
import com.sns.backend.entity.User;
import com.sns.backend.repository.FollowRepository;
import com.sns.backend.repository.FollowRequestRepository;
import com.sns.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

import static com.sns.backend.util.TxUtils.afterCommit;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FollowService {

    private final FollowRepository followRepository;
    private final FollowRequestRepository followRequestRepository;
    private final UserRepository userRepository;

    // ✅ 알림 주입
    private final NotificationService notificationService;

    /** 팔로우 요청 보내기 (멱등) */
    @Transactional
    public FollowRequestDTO sendFollowRequest(Long requesterId, Long targetId) {
        if (requesterId.equals(targetId)) {
            throw new IllegalArgumentException("You cannot send a request to yourself.");
        }

        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new IllegalArgumentException("Requester not found"));
        User target = userRepository.findById(targetId)
                .orElseThrow(() -> new IllegalArgumentException("Target not found"));

        // 이미 서로 팔로우면 요청 불가
        boolean reqFollowsTgt = followRepository
                .existsByFollower_UserIdAndFollowed_UserId(requesterId, targetId);
        boolean tgtFollowsReq = followRepository
                .existsByFollower_UserIdAndFollowed_UserId(targetId, requesterId);
        if (reqFollowsTgt && tgtFollowsReq) {
            throw new IllegalStateException("Already following each other.");
        }

        // 같은 쌍의 PENDING 요청이 이미 있으면 그걸 반환(멱등)
        FollowRequest pending = followRequestRepository
                .findTopByRequester_UserIdAndTarget_UserIdAndStatusOrderByRequestedAtDesc(
                        requesterId, targetId, FollowRequest.Status.PENDING
                )
                .orElse(null);
        if (pending != null) {
            return FollowRequestDTO.fromEntity(pending);
        }

        FollowRequest saved = followRequestRepository.save(FollowRequest.builder()
                .requester(requester)
                .target(target)
                .status(FollowRequest.Status.PENDING)
                .requestedAt(LocalDateTime.now())
                .build());

        // ✅ 커밋 후: 대상자에게 "팔로우 요청" 알림
        afterCommit(() -> notificationService.notifyFollowRequest(
                requesterId,
                requester.getDisplayName(),
                saved.getFollowRequestId(),   // 엔티티의 PK 게터명에 맞춰주세요
                targetId
        ));

        return FollowRequestDTO.fromEntity(saved);
    }

    /** 팔로우 요청 수락 */
    @Transactional
    public FollowDTO acceptFollowRequest(Long followRequestId, Long meUserId) {
        FollowRequest request = followRequestRepository.findById(followRequestId)
                .orElseThrow(() -> new IllegalArgumentException("Follow request not found"));

        // 권한 체크(요청 대상자만 가능)
        if (!request.getTarget().getUserId().equals(meUserId)) {
            throw new AccessDeniedException("You are not allowed to accept this request.");
        }

        // 멱등 처리
        if (request.getStatus() == FollowRequest.Status.ACCEPTED) {
            Follow existed = followRepository
                    .findTopByFollower_UserIdAndFollowed_UserIdOrderByCreatedAtDesc(
                            request.getRequester().getUserId(),
                            request.getTarget().getUserId()
                    )
                    .orElse(null);
            if (existed != null) return mapToDto(existed);
        } else if (request.getStatus() == FollowRequest.Status.REJECTED) {
            throw new IllegalStateException("This request was already rejected.");
        }

        // 상태 갱신
        request.setStatus(FollowRequest.Status.ACCEPTED);

        // 양방향 follow 생성(있으면 건너뜀)
        Follow follow1 = null;
        if (!followRepository.existsByFollower_UserIdAndFollowed_UserId(
                request.getRequester().getUserId(), request.getTarget().getUserId())) {
            follow1 = Follow.builder()
                    .follower(request.getRequester())
                    .followed(request.getTarget())
                    .createdAt(LocalDateTime.now())
                    .build();
            followRepository.save(follow1);
        }
        if (!followRepository.existsByFollower_UserIdAndFollowed_UserId(
                request.getTarget().getUserId(), request.getRequester().getUserId())) {
            Follow follow2 = Follow.builder()
                    .follower(request.getTarget())
                    .followed(request.getRequester())
                    .createdAt(LocalDateTime.now())
                    .build();
            followRepository.save(follow2);
        }

        // 반대방향 PENDING 정리
        followRequestRepository.deleteOppositePending(
                request.getRequester().getUserId(),
                request.getTarget().getUserId()
        );

        // 반환 (요청자 -> 대상자 우선)
        final Follow ensured;
        if (follow1 == null) {
            ensured = followRepository
                    .findTopByFollower_UserIdAndFollowed_UserIdOrderByCreatedAtDesc(
                            request.getRequester().getUserId(),
                            request.getTarget().getUserId()
                    )
                    .orElseThrow(() -> new IllegalStateException("Follow link missing unexpectedly."));
        } else {
            ensured = follow1;
        }

        // ✅ 커밋 후: "팔로우 요청 수락" 알림 (요청자에게)
        Long approverId = request.getTarget().getUserId();
        String approverName = request.getTarget().getDisplayName();
        Long requesterId = request.getRequester().getUserId();
        Long followId   = ensured.getFollowId();

        afterCommit(() -> notificationService.notifyFollowAccepted(
                approverId,         // 수락자
                approverName,
                requesterId,        // 요청 보낸 사람
                request.getFollowRequestId(),
                followId
        ));

        return mapToDto(ensured);
    }

    /** 팔로우 요청 거절 (요청 '대상자'만 가능) */
    @Transactional
    public FollowRequestDTO rejectFollowRequest(Long followRequestId, Long meUserId) {
        FollowRequest request = followRequestRepository.findById(followRequestId)
                .orElseThrow(() -> new IllegalArgumentException("Follow request not found"));

        if (!request.getTarget().getUserId().equals(meUserId)) {
            throw new AccessDeniedException("You are not allowed to reject this request.");
        }

        if (request.getStatus() == FollowRequest.Status.ACCEPTED) {
            throw new IllegalStateException("This request was already accepted.");
        }
        if (request.getStatus() == FollowRequest.Status.REJECTED) {
            // 멱등: 이미 거절이면 알림 재발송은 하지 않음
            return FollowRequestDTO.fromEntity(request);
        }

        request.setStatus(FollowRequest.Status.REJECTED);

        return FollowRequestDTO.fromEntity(request);
    }

    /** (옵션) 내가 보낸 팔로우 요청 취소 */
    @Transactional
    public void cancelFollowRequest(Long followRequestId, Long meUserId) {
        FollowRequest request = followRequestRepository.findById(followRequestId)
                .orElseThrow(() -> new IllegalArgumentException("Follow request not found"));

        if (!request.getRequester().getUserId().equals(meUserId)) {
            throw new AccessDeniedException("You are not allowed to cancel this request.");
        }
        if (request.getStatus() != FollowRequest.Status.PENDING) {
            throw new IllegalStateException("Only pending requests can be cancelled.");
        }
        followRequestRepository.delete(request);

        // 취소 알림은 일반적으로 생략(원하시면 notifyFollowCanceled(...) 추가)
    }

    /** 팔로우 관계 삭제 */
    @Transactional
    public void removeFollowBetween(Long me, Long targetId) {
        if (Objects.equals(me, targetId)) {
            throw new IllegalArgumentException("자기 자신과의 팔로우 관계는 삭제할 수 없습니다.");
        }
        followRepository.deleteByFollower_UserIdAndFollowed_UserId(me, targetId);
        followRepository.deleteByFollower_UserIdAndFollowed_UserId(targetId, me);
        followRequestRepository.deleteAllBetween(me, targetId);
        // 언팔 알림 필요시 여기에서 별도 트리거 가능
    }

    // ===== 조회 메서드/유틸은 기존 그대로 =====

    public List<Long> getFollowedUserIds(Long followerId) {
        return followRepository.findFollowedUserIdsByFollowerId(followerId);
    }

    public List<FollowDTO> getFollowees(Long followerId) {
        return followRepository.findFolloweesWithProfileByFollowerId(followerId).stream()
                .map(r -> FollowDTO.of(
                        r.getFollowedId(), r.getFollowedDisplayName(), r.getFollowedProfileImageUrl(),
                        r.getCreatedAt()
                ))
                .toList();
    }

    public boolean isFollowing(Long followerId, Long followedId) {
        return followRepository.existsByFollower_UserIdAndFollowed_UserId(followerId, followedId);
    }

    public List<FollowRequestDTO> getReceivedFollowRequests(Long targetId) {
        return followRequestRepository
                .findAllByTarget_UserIdAndStatus(targetId, FollowRequest.Status.PENDING)
                .stream().map(FollowRequestDTO::fromEntity).toList();
    }

    public List<FollowRequestDTO> getSentFollowRequests(Long requesterId) {
        return followRequestRepository
                .findAllByRequester_UserIdAndStatus(requesterId, FollowRequest.Status.PENDING)
                .stream().map(FollowRequestDTO::fromEntity).toList();
    }

    private FollowDTO mapToDto(Follow f) {
        return FollowDTO.builder()
                .followId(f.getFollowId())
                .followerId(f.getFollower().getUserId())
                .followerDisplayName(f.getFollower().getDisplayName())
                .followedId(f.getFollowed().getUserId())
                .followedDisplayName(f.getFollowed().getDisplayName())
                .createdAt(f.getCreatedAt())
                .build();
    }
}
