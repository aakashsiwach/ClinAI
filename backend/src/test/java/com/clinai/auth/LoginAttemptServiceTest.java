package com.clinai.auth;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class LoginAttemptServiceTest {
    @Test
    void usesSeparateHashedBucketsForEmailAndIp() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        LoginAttemptService service = new LoginAttemptService(jdbc);

        assertFalse(service.isBlocked("User@Example.Test", "192.0.2.10"));

        verify(jdbc).queryForObject(contains("bucket_key IN (?, ?)"), eq(Integer.class),
                argThat(args -> args.length == 2
                        && !args[0].toString().contains("User")
                        && !args[1].toString().contains("192.0.2.10")));
    }

    @Test
    void incrementsBothAccountAndIpBucketsAfterFailure() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LoginAttemptService service = new LoginAttemptService(jdbc);

        service.recordFailure("user@example.test", "192.0.2.10");

        verify(jdbc, times(2)).update(contains("ON CONFLICT (bucket_key) DO UPDATE"), any(), eq(5));
    }

    @Test
    void clearsBothBucketsAfterSuccessfulLogin() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        LoginAttemptService service = new LoginAttemptService(jdbc);

        service.recordSuccess("user@example.test", "192.0.2.10");

        verify(jdbc).update(contains("DELETE FROM auth_login_attempt_buckets"), any(), any());
    }
}
