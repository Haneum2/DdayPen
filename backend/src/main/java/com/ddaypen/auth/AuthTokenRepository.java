package com.ddaypen.auth;

import com.ddaypen.user.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {

    Optional<AuthToken> findByTokenHashAndType(String tokenHash, AuthToken.Type type);

    Optional<AuthToken> findFirstByUserAndTypeOrderByCreatedAtDesc(User user, AuthToken.Type type);

    /** 유효시간이 지난 토큰(쓴 것 포함). 링크는 이미 못 쓰므로 남길 이유가 없다 */
    @Modifying
    @Query("delete from AuthToken t where t.expiresAt < :now")
    int deleteExpired(java.time.Instant now);

    @Modifying
    @Query("delete from AuthToken t where t.user = :user and t.type = :type and t.usedAt is null")
    void deleteUnused(User user, AuthToken.Type type);
}
