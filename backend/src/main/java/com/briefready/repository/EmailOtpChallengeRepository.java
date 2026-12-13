package com.briefready.repository;

import com.briefready.entity.EmailOtpChallenge;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Optional;

public interface EmailOtpChallengeRepository extends JpaRepository<EmailOtpChallenge, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select challenge from EmailOtpChallenge challenge where challenge.email = :email")
    Optional<EmailOtpChallenge> findByEmailForUpdate(@Param("email") String email);

    Optional<EmailOtpChallenge> findByEmail(String email);

    long deleteByRateWindowStartedAtBefore(Instant cutoff);
}
