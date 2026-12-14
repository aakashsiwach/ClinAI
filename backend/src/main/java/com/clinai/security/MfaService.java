package com.clinai.security;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.*;
@Service
public class MfaService {
 private final JdbcTemplate jdbc;private final TotpService totp;private final SecretCryptoService crypto;
 public MfaService(JdbcTemplate j,TotpService t,SecretCryptoService c){jdbc=j;totp=t;crypto=c;}
 public boolean enabled(UUID user){Integer n=jdbc.queryForObject("SELECT count(*) FROM user_mfa_credentials WHERE user_id=? AND enabled=true",Integer.class,user);return n!=null&&n>0;}
 public String beginEnrollment(UUID user){if(enabled(user))throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,"MFA is already enabled; recovery requires administrator-assisted reset");String secret=totp.newSecret();jdbc.update("""
 INSERT INTO user_mfa_credentials(user_id,secret_ciphertext,enabled) VALUES(?,?,false)
 ON CONFLICT(user_id) DO UPDATE SET secret_ciphertext=EXCLUDED.secret_ciphertext,enabled=false,enrolled_at=NULL,last_verified_step=NULL,enrollment_attempts=0,updated_at=now()
 """,user,crypto.encrypt(secret));return secret;}
 @Transactional public boolean enable(UUID user,String code){Map<String,Object> row=jdbc.queryForMap("SELECT secret_ciphertext,enrollment_attempts FROM user_mfa_credentials WHERE user_id=? AND enabled=false FOR UPDATE",user);int attempts=((Number)row.get("enrollment_attempts")).intValue();if(attempts>=5)throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.TOO_MANY_REQUESTS,"MFA enrollment attempts exhausted; restart enrollment");jdbc.update("UPDATE user_mfa_credentials SET enrollment_attempts=enrollment_attempts+1 WHERE user_id=?",user);String secret=crypto.decrypt((String)row.get("secret_ciphertext"));long step=totp.matchingStep(secret,code,Instant.now());if(step<0)return false;jdbc.update("UPDATE user_mfa_credentials SET enabled=true,enrolled_at=now(),last_verified_step=?,updated_at=now() WHERE user_id=?",step,user);return true;}
 public UUID createChallenge(UUID user,String token){UUID id=UUID.randomUUID();jdbc.update("INSERT INTO mfa_login_challenges(id,user_id,challenge_hash,expires_at) VALUES(?,?,?,?)",id,user,TokenHashing.hash(token),Timestamp.from(Instant.now().plusSeconds(300)));return id;}
 @Transactional public UUID verifyChallenge(String token,String code){List<Map<String,Object>> rows=jdbc.queryForList("SELECT id,user_id,attempts FROM mfa_login_challenges WHERE challenge_hash=? AND consumed_at IS NULL AND expires_at>now() FOR UPDATE",TokenHashing.hash(token));if(rows.isEmpty())return null;Map<String,Object> r=rows.get(0);UUID id=(UUID)r.get("id"),user=(UUID)r.get("user_id");int attempts=((Number)r.get("attempts")).intValue();if(attempts>=5)return null;jdbc.update("UPDATE mfa_login_challenges SET attempts=attempts+1 WHERE id=?",id);Map<String,Object> c=jdbc.queryForMap("SELECT secret_ciphertext,last_verified_step FROM user_mfa_credentials WHERE user_id=? AND enabled=true",user);long step=totp.matchingStep(crypto.decrypt((String)c.get("secret_ciphertext")),code,Instant.now());if(step<0|| (c.get("last_verified_step")!=null&&step<=((Number)c.get("last_verified_step")).longValue()))return null;jdbc.update("UPDATE user_mfa_credentials SET last_verified_step=?,updated_at=now() WHERE user_id=?",step,user);jdbc.update("UPDATE mfa_login_challenges SET consumed_at=now() WHERE id=?",id);return user;}
 public UUID userForChallenge(String token){return jdbc.query("SELECT user_id FROM mfa_login_challenges WHERE challenge_hash=? AND consumed_at IS NULL AND expires_at>now()",rs->rs.next()?rs.getObject(1,UUID.class):null,TokenHashing.hash(token));}
}