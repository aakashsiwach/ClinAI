package com.clinai.security;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TokenRevocationServiceTest {
    @Test
    void reportsPersistedRevocation() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(UUID.class))).thenReturn(1);
        TokenRevocationService service = new TokenRevocationService(jdbc);

        assertTrue(service.isRevoked(UUID.randomUUID()));
    }

    @Test
    void persistsRevocationAndPrunesExpiredEntries() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TokenRevocationService service = new TokenRevocationService(jdbc);
        UUID tokenId = UUID.randomUUID();

        service.revoke(tokenId, Date.from(Instant.now().plusSeconds(300)));

        verify(jdbc).update(contains("INSERT INTO revoked_access_tokens"), eq(tokenId), any(Instant.class));
        verify(jdbc).update(contains("DELETE FROM revoked_access_tokens"));
    }

    @Test
    void doesNotPersistAlreadyExpiredToken() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        TokenRevocationService service = new TokenRevocationService(jdbc);

        service.revoke(UUID.randomUUID(), Date.from(Instant.now().minusSeconds(1)));

        verifyNoInteractions(jdbc);
    }
}
