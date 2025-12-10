package com.sns.backend.repository;

import com.sns.backend.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByLoginId(String loginId);

    Optional<User> findByEmail(String email);

    Optional<User> findByDisplayName(String displayName);

    boolean existsByDisplayNameIgnoreCase(String displayName);

    Optional<User> findByDisplayNameIgnoreCase(String displayName);

    @Query("""
    SELECT u FROM User u
    WHERE LOWER(u.displayName) LIKE LOWER(:pattern) ESCAPE '\\'
    ORDER BY u.userId DESC
    """)
    Page<User> searchByDisplayNameLike(@Param("pattern") String pattern, Pageable pageable);

    // 케이스 무시 버전(선호)
    @Query("select u from User u where lower(u.loginId) in :loginIds")
    List<User> findByLoginIdInLower(@org.springframework.data.repository.query.Param("loginIds") Collection<String> loginIdsLower);


}
