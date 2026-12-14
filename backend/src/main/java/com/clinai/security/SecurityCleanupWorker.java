package com.clinai.security;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
@Component
public class SecurityCleanupWorker {
 private final JdbcTemplate jdbc;
 public SecurityCleanupWorker(JdbcTemplate j){jdbc=j;}
 @Scheduled(fixedDelayString="${app.security.cleanup-ms:3600000}")
 public void cleanup(){jdbc.update("DELETE FROM mfa_login_challenges WHERE expires_at<=now() OR consumed_at<now()-interval '1 day'");jdbc.update("DELETE FROM password_reset_tokens WHERE expires_at<=now() OR consumed_at<now()-interval '1 day'");jdbc.update("DELETE FROM refresh_tokens WHERE expires_at<=now() OR (revoked_at<now()-interval '7 days')");jdbc.update("DELETE FROM revoked_access_tokens WHERE expires_at<=now()");jdbc.update("DELETE FROM auth_login_attempt_buckets WHERE updated_at<now()-interval '1 day' AND (locked_until IS NULL OR locked_until<now())");}
}