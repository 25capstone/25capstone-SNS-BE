// com.sns.backend.repository.HashtagRepository
package com.sns.backend.repository;

import com.sns.backend.entity.Hashtag;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HashtagRepository extends JpaRepository<Hashtag, Long> {
    Optional<Hashtag> findByTag(String tag);
    boolean existsByTag(String tag);
}
