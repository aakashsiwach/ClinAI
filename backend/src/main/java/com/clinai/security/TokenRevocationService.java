package com.clinai.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class TokenRevocationService {
    private final JdbcTemplate jdbc;

    public TokenRevocationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isRevoked(UUID tokenId) {
        Integer count = jdbc.queryForObject(
                "SELECT count(*) FROM revoked_access_tokens WHERE token_id=? AND expires_at>now()",
                Integer.class, tokenId);
        return count != null && count > 0;
    }

    public void revoke(UUID tokenId, Date expiration) {
        Instant expiresAt = expiration.toInstant();
        if (!expiresAt.isAfter(Instant.now())) return;
        jdbc.update("""
            INSERT INTO revoked_access_tokens(token_id,expires_at)
            VALUES (?,?)
            ON CONFLICT (token_id) DO NOTHING
            """, tokenId, expiresAt);
        jdbc.update("DELETE FROM revoked_access_tokens WHERE expires_at<=now()");
    }
}
