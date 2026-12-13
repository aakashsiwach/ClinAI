package com.clinai.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

@Service
public class LoginAttemptService {
    private static final int MAX_FAILURES = 5;
    private final JdbcTemplate jdbc;

    public LoginAttemptService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public boolean isBlocked(String email, String remoteAddress) {
        List<String> keys = keys(email, remoteAddress);
        Integer blocked = jdbc.queryForObject("""
            SELECT count(*) FROM auth_login_attempt_buckets
            WHERE bucket_key IN (?, ?) AND locked_until > now()
            """, Integer.class, keys.get(0), keys.get(1));
        return blocked != null && blocked > 0;
    }

    public void recordFailure(String email, String remoteAddress) {
        for (String key : keys(email, remoteAddress)) {
            jdbc.update("""
                INSERT INTO auth_login_attempt_buckets
                    (bucket_key, window_started_at, failed_attempts, locked_until, updated_at)
                VALUES (?, now(), 1, NULL, now())
                ON CONFLICT (bucket_key) DO UPDATE SET
                    failed_attempts = CASE
                        WHEN auth_login_attempt_buckets.window_started_at < now() - interval '15 minutes'
                        THEN 1 ELSE auth_login_attempt_buckets.failed_attempts + 1 END,
                    window_started_at = CASE
                        WHEN auth_login_attempt_buckets.window_started_at < now() - interval '15 minutes'
                        THEN now() ELSE auth_login_attempt_buckets.window_started_at END,
                    locked_until = CASE
                        WHEN auth_login_attempt_buckets.window_started_at < now() - interval '15 minutes'
                        THEN NULL
                        WHEN auth_login_attempt_buckets.failed_attempts + 1 >= ?
                        THEN now() + interval '15 minutes'
                        ELSE auth_login_attempt_buckets.locked_until END,
                    updated_at = now()
                """, key, MAX_FAILURES);
        }
    }

    public void recordSuccess(String email, String remoteAddress) {
        List<String> keys = keys(email, remoteAddress);
        jdbc.update("DELETE FROM auth_login_attempt_buckets WHERE bucket_key IN (?, ?)",
                keys.get(0), keys.get(1));
    }

    private List<String> keys(String email, String remoteAddress) {
        return List.of(hash("email:" + email.trim().toLowerCase()),
                hash("ip:" + remoteAddress));
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }
}
