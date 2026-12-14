package com.clinai.security;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.*;
@Service
public class RefreshTokenService {
 private final JdbcTemplate jdbc;private final long lifetime;
 public RefreshTokenService(JdbcTemplate jdbc,@Value("${app.auth.refresh-expiration-ms:2592000000}") long lifetime){this.jdbc=jdbc;if(lifetime<60000||lifetime>7776000000L)throw new IllegalArgumentException("Refresh lifetime must be 1 minute..90 days");this.lifetime=lifetime;}
 public String issue(UUID userId,UUID family){String raw=TokenHashing.randomToken();jdbc.update("INSERT INTO refresh_tokens(user_id,family_id,token_hash,expires_at) VALUES(?,?,?,?)",userId,family,TokenHashing.hash(raw),Instant.now().plusMillis(lifetime));return raw;}
 @Transactional public UUID rotate(String raw){String hash=TokenHashing.hash(raw);List<Map<String,Object>> rows=jdbc.queryForList("SELECT id,user_id,family_id,expires_at,consumed_at,revoked_at FROM refresh_tokens WHERE token_hash=? FOR UPDATE",hash);if(rows.isEmpty())return null;Map<String,Object> row=rows.get(0);UUID family=(UUID)row.get("family_id");if(row.get("consumed_at")!=null||row.get("revoked_at")!=null){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL",family);return null;}Boolean valid=jdbc.queryForObject("SELECT expires_at>now() FROM refresh_tokens WHERE id=?",Boolean.class,row.get("id"));if(!Boolean.TRUE.equals(valid))return null;int changed=jdbc.update("UPDATE refresh_tokens SET consumed_at=now() WHERE id=? AND consumed_at IS NULL AND revoked_at IS NULL",row.get("id"));if(changed!=1)return null;return (UUID)row.get("user_id");}
 public void revoke(String raw){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE token_hash=? AND revoked_at IS NULL",TokenHashing.hash(raw));}
 public UUID familyFor(String raw){return jdbc.query("SELECT family_id FROM refresh_tokens WHERE token_hash=?",rs->rs.next()?rs.getObject(1,UUID.class):null,TokenHashing.hash(raw));}
}