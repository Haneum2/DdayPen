package com.ddaypen.auth;

import com.ddaypen.user.User;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

interface AuthTokenRepository extends JpaRepository<AuthToken, Long> {

    Optional<AuthToken> findByTokenHashAndType(String tokenHash, AuthToken.Type type);

    Optional<AuthToken> findFirstByUserAndTypeOrderByCreatedAtDesc(User user, AuthToken.Type type);

    @Modifying
    @Query("delete from AuthToken t where t.user = :user and t.type = :type and t.usedAt is null")
    void deleteUnused(User user, AuthToken.Type type);
}
