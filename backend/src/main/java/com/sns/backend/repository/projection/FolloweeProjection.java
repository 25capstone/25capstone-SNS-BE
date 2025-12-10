// src/main/java/com/sns/backend/repository/projection/FollowProjection.java
package com.sns.backend.repository.projection;

public interface FolloweeProjection {
    Long getUserId();
    String getDisplayName();
    String getProfileImageUrl();
}
