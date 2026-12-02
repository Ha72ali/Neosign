package com.neotecx.neosign.user;

import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository
        extends JpaRepository<User, Long> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("""
        SELECT u FROM User u
        WHERE (
            :search = ''
            OR LOCATE(:search, LOWER(u.email)) > 0
            OR LOCATE(:search, LOWER(u.fullName)) > 0
        )
        AND (:status IS NULL OR u.status = :status)
        """)
    Page<User> searchUsers(
        @Param("search") String search,
        @Param("status") UserStatus status,
        Pageable pageable
    );
}
