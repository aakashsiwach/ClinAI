package com.clinai.auth;

import com.clinai.security.MailDeliveryService;
import com.clinai.security.TokenHashing;
import com.clinai.user.AppUser;
import com.clinai.user.AppUserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.UUID;

@Service
public class PasswordResetService {
 private static final Logger log=LoggerFactory.getLogger(PasswordResetService.class);
 private final JdbcTemplate jdbc;private final AppUserRepository users;private final PasswordEncoder encoder;private final MailDeliveryService mail;
 public PasswordResetService(JdbcTemplate j,AppUserRepository u,PasswordEncoder e,MailDeliveryService m){jdbc=j;users=u;encoder=e;mail=m;}
 public void request(String email){
  if(!mail.available())return;
  users.findByEmailIgnoreCase(email).filter(AppUser::isActive).ifPresent(user->{
   Integer recent=jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens WHERE user_id=? AND created_at>now()-interval '1 hour'",Integer.class,user.getId());
   if(recent!=null&&recent>=3)return;
   String token=TokenHashing.randomToken();
   UUID tokenId=jdbc.queryForObject("INSERT INTO password_reset_tokens(user_id,token_hash,expires_at) VALUES(?,?,?) RETURNING id",UUID.class,user.getId(),TokenHashing.hash(token),Timestamp.from(Instant.now().plusSeconds(1800)));
   try{mail.send(user.getEmail(),"ClinAI password reset","Use this one-time password reset token within 30 minutes:\n\n"+token+"\n\nIf you did not request this, ignore this email.");}
   catch(RuntimeException e){jdbc.update("DELETE FROM password_reset_tokens WHERE id=?",tokenId);log.warn("Password reset email delivery failed for user {}",user.getId());}
  });
 }
 @Transactional public boolean reset(String token,String newPassword){
  var rows=jdbc.queryForList("SELECT id,user_id FROM password_reset_tokens WHERE token_hash=? AND consumed_at IS NULL AND expires_at>now() FOR UPDATE",TokenHashing.hash(token));
  if(rows.isEmpty())return false;
  UUID id=(UUID)rows.get(0).get("id"),user=(UUID)rows.get(0).get("user_id");
  jdbc.update("UPDATE password_reset_tokens SET consumed_at=now() WHERE id=?",id);
  jdbc.update("UPDATE app_users SET password_hash=?,password_changed_at=now(),updated_at=now() WHERE id=?",encoder.encode(newPassword),user);
  jdbc.update("UPDATE refresh_tokens SET revoked_at=now() WHERE user_id=? AND revoked_at IS NULL",user);
  jdbc.update("DELETE FROM mfa_login_challenges WHERE user_id=?",user);
  return true;
 }
}
