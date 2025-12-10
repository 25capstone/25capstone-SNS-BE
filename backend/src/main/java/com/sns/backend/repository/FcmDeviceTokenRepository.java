package com.sns.backend.repository;

import com.sns.backend.entity.FcmDeviceToken;
import com.sns.backend.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface FcmDeviceTokenRepository extends JpaRepository<FcmDeviceToken, Long> {
    List<FcmDeviceToken> findByUser(User user);
    List<FcmDeviceToken> findByUser_UserIdIn(List<Long> userIds);
    Optional<FcmDeviceToken> findByToken(String token);
    void deleteByToken(String token);
}
