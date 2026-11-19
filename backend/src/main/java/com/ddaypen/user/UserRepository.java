package com.ddaypen.user;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByLoginId(String loginId);

    Optional<User> findByEmail(String email);

    boolean existsByLoginId(String loginId);

    boolean existsByEmail(String email);

    /** 가입 후 기준 시각 전까지 인증하지 않은 계정을 지운다. 과목·메모·토큰 등은 DB cascade로 함께 지워진다 */
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query(
            "delete from User u where u.emailVerified = false and u.createdAt < :before")
    int deleteUnverifiedCreatedBefore(java.time.Instant before);
}
