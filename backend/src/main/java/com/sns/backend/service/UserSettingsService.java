package com.sns.backend.service;

import com.sns.backend.dto.UserSettingsDTO;
import com.sns.backend.entity.User;
import com.sns.backend.infra.S3Uploader;
import com.sns.backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.net.URL;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class UserSettingsService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final S3Uploader s3Uploader;

    @Transactional
    public void changePassword(Long me, UserSettingsDTO.ChangePasswordRequest req) {
        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        if (user.getProvider() != User.Provider.LOCAL) {
            throw new IllegalArgumentException("OAuth 계정은 로컬 비밀번호를 변경할 수 없습니다.");
        }
        if (!passwordEncoder.matches(req.getCurrentPassword(), user.getPassword())) {
            throw new IllegalArgumentException("현재 비밀번호가 올바르지 않습니다.");
        }
        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
    }

    @Transactional
    public UserSettingsDTO.ProfileResponse updateProfile(Long me, UserSettingsDTO.UpdateProfileRequest req) {
        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        // ===== 닉네임(displayName) 변경 처리 =====
        if (req.getDisplayName() != null) {
            String raw = req.getDisplayName().trim();

            if (raw.isEmpty()) {
                throw new IllegalArgumentException("닉네임은 비워둘 수 없습니다.");
            }
            // 1) 형식/길이 검증 (예: 2~20자, 한영/숫자/밑줄/점/하이픈만 허용)
            if (raw.length() < 2 || raw.length() > 20) {
                throw new IllegalArgumentException("닉네임은 2~20자여야 합니다.");
            }
            if (!raw.matches("^[A-Za-z0-9가-힣._-]+$")) {
                throw new IllegalArgumentException("닉네임은 한글/영문/숫자/._-만 사용할 수 있습니다.");
            }
            // 2) 공백 정규화(연속 공백 제거 등 필요 시)
            String normalized = raw.replaceAll("\\s+", ""); // 공백 미허용 예시. 허용하려면 규칙 조정.

            // 3) 동일값(대소문자 무시) 변경 시도 방지
            String current = user.getDisplayName();
            if (current != null && current.equalsIgnoreCase(normalized)) {
                // 그대로 두고 진행 (불필요한 중복 쿼리 방지)
            } else {
                // 4) 예약어 금지(옵션)
                Set<String> reserved = Set.of("admin","administrator","root","owner","system");
                if (reserved.contains(normalized.toLowerCase())) {
                    throw new IllegalArgumentException("사용할 수 없는 닉네임입니다.");
                }
                // 5) 중복 검사
                if (userRepository.existsByDisplayNameIgnoreCase(normalized)) {
                    throw new IllegalArgumentException("이미 사용 중인 닉네임입니다.");
                }
                user.setDisplayName(normalized);
            }
        }
        if (req.getDisplayName() != null && !req.getDisplayName().isBlank()) {
            user.setDisplayName(req.getDisplayName().trim());
        }
        if (req.getVisibility() != null) {
            // ENUM: PUBLIC | FOLLOWERS
            user.setVisibility(req.getVisibility());
        }
        return UserSettingsDTO.ProfileResponse.from(user);
    }

    /** JWT 로그아웃: 서버 상태 없음(클라에서 토큰 삭제). 필요 시 블랙리스트 연동 */
    public void logout(String accessToken) {
        // ex) blacklistService.add(accessToken, ttl);
    }

    @Transactional
    public void deleteAccount(Long me, UserSettingsDTO.DeleteAccountRequest req) {
        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        if (user.getProvider() == User.Provider.LOCAL) {
            if (req == null || req.getPassword() == null ||
                    !passwordEncoder.matches(req.getPassword(), user.getPassword())) {
                throw new IllegalArgumentException("비밀번호 확인이 필요합니다.");
            }
        }
        userRepository.delete(user);
    }

    // ============ 프로필 이미지 (S3Uploader 재사용) ============

    /**
     * 프로필 이미지 업서트(생성/수정 통합)
     * - 파일을 S3에 업로드 (키: profiles/{userId}/{uuid}.{ext} 형태)
     * - 이전 이미지가 있으면 S3에서 삭제
     * - DB에는 공개 URL을 저장 (profile_image_url)
     * @return 최종 공개 URL
     */
    @Transactional
    public String upsertProfileImage(Long me, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("업로드할 파일이 없습니다.");
        }
        // 간단 MIME 방어(필요 시 화이트리스트 강화)
        String ct = file.getContentType();
        if (ct == null || !ct.startsWith("image/")) {
            throw new IllegalArgumentException("이미지 파일만 업로드할 수 있습니다.");
        }
        long maxBytes = 5L * 1024 * 1024; // 5MB 예시
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("파일 용량이 5MB를 초과했습니다.");
        }

        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        // ✅ S3Uploader 사용 (base-folder=profiles 설정 기준, feedId 자리에 userId 사용)
        S3Uploader.UploadedImage uploaded = s3Uploader.upload(file, me);
        String newUrl = uploaded.getUrl();

        // (선택) 이전 이미지 제거
        String oldUrl = user.getProfileImageUrl();
        if (oldUrl != null && !oldUrl.isBlank()) {
            String oldKey = extractKeyFromUrl(oldUrl);
            if (oldKey != null && !oldKey.equals(uploaded.getKey())) {
                s3Uploader.delete(oldKey);
            }
        }

        // DB 반영
        user.setProfileImageUrl(newUrl);
        // JPA dirty checking으로 flush

        return newUrl;
    }

    /**
     * 프로필 이미지 삭제
     * - S3에서 기존 객체 삭제
     * - DB profile_image_url = null
     */
    @Transactional
    public void deleteProfileImage(Long me) {
        User user = userRepository.findById(me)
                .orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

        String oldUrl = user.getProfileImageUrl();
        if (oldUrl == null || oldUrl.isBlank()) return;

        String key = extractKeyFromUrl(oldUrl);
        if (key != null) {
            s3Uploader.delete(key);
        }
        user.setProfileImageUrl(null);
    }

    // ============ 헬퍼 ============

    /** 공개 URL에서 S3 object key만 추출(도메인에 상관없이 path로 추출) */
    private String extractKeyFromUrl(String url) {
        try {
            URL u = new URL(url);
            String path = u.getPath();      // "/profiles/123/uuid.png"
            return (path != null && path.length() > 1) ? path.substring(1) : null; // "profiles/123/uuid.png"
        } catch (Exception e) {
            return null;
        }
    }
}
