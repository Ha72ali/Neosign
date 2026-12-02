package com.neotecx.neosign.user.dto;

import com.neotecx.neosign.user.User;
import com.neotecx.neosign.user.UserStatus;
import java.time.Instant;

public record UserResponse(
    Long id,
    String email,
    String fullName,
    UserStatus status,
    Instant createdAt,
    Instant lastLoginAt
) {

    public static UserResponse from(User user) {

        return new UserResponse(
            user.getId(),
            user.getEmail(),
            user.getFullName(),
            user.getStatus(),
            user.getCreatedAt(),
            user.getLastLoginAt()
        );
    }
}
