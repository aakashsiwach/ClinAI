package com.clinai.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.*;

@Service
public class RefreshTokenService {
 private final JdbcTemplate jdbc;private final long lifetime;
 public RefreshTokenService(JdbcTemplate jdbc,@Value("${app.auth.refresh-expiration-ms:2592000000}") long lifetime){this.jdbc=jdbc;if(lifetime<60000||lifetime>7776000000L)throw new IllegalArgumentException("Refresh lifetime must be 1 minute..90 days");this.lifetime=lifetime;}
 public String issue(UUID userId,UUID family){String raw=TokenHashing.randomToken();jdbc.update("INSERT INTO refresh_tokens(user_id,family_id,token_hash,expires_at) VALUES(?,?,?,?)",userId,family,TokenHashing.hash(raw),Timestamp.from(Instant.now().plusMillis(lifetime)));return raw;}
 @Transactional public Rotation rotate(String raw){
  String hash=TokenHashing.hash(raw);List<Map<String,Object>> rows=jdbc.queryForList("SELECT id,user_id,family_id,consumed_at,revoked_at FROM refresh_tokens WHERE token_hash=? FOR UPDATE",hash);
  if(rows.isEmpty())return null;Map<String,Object> row=rows.get(0);UUID family=(UUID)row.get("family_id");
  if(row.get("consumed_at")!=null||row.get("revoked_at")!=null){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL",family);return null;}
  Boolean valid=jdbc.queryForObject("SELECT expires_at>now() FROM refresh_tokens WHERE id=?",Boolean.class,row.get("id"));
  if(!Boolean.TRUE.equals(valid)){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL",family);return null;}
  UUID replacementId=UUID.randomUUID();String replacement=TokenHashing.randomToken();
  jdbc.update("INSERT INTO refresh_tokens(id,user_id,family_id,token_hash,expires_at) VALUES(?,?,?,?,?)",replacementId,row.get("user_id"),family,TokenHashing.hash(replacement),Timestamp.from(Instant.now().plusMillis(lifetime)));
  int changed=jdbc.update("UPDATE refresh_tokens SET consumed_at=now(),replaced_by=? WHERE id=? AND consumed_at IS NULL AND revoked_at IS NULL",replacementId,row.get("id"));
  if(changed!=1){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL",family);return null;}
  return new Rotation((UUID)row.get("user_id"),family,replacement);
 }
 public void revokeFamily(UUID family){if(family!=null)jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE family_id=? AND revoked_at IS NULL",family);}
 public void revoke(String raw){jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE token_hash=? AND revoked_at IS NULL",TokenHashing.hash(raw));}
 public record Rotation(UUID userId,UUID familyId,String refreshToken){}
}
