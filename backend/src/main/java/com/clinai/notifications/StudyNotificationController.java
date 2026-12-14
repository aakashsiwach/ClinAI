package com.clinai.notifications;
import com.clinai.security.StudyAccessService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/notifications")
public class StudyNotificationController {
 private final JdbcTemplate jdbc;private final StudyAccessService access;
 public StudyNotificationController(JdbcTemplate j,StudyAccessService a){jdbc=j;access=a;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> create(@PathVariable UUID studyId,@Valid @RequestBody Request r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT");
  if(!Set.of("IN_APP","EMAIL").contains(r.channel()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported notification channel");
  Integer member=jdbc.queryForObject("SELECT count(*) FROM app_users u WHERE u.id=? AND u.is_active=true AND (EXISTS(SELECT 1 FROM study_user_access a WHERE a.study_id=? AND a.user_id=u.id) OR EXISTS(SELECT 1 FROM user_roles ur JOIN roles ro ON ro.id=ur.role_id WHERE ur.user_id=u.id AND ro.name='ADMIN'))",Integer.class,r.recipientId(),studyId);
  if(member==null||member==0)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Recipient is not an active study member");
  UUID id=jdbc.queryForObject("INSERT INTO study_notifications(study_id,recipient_id,notification_type,message,related_entity_type,related_entity_id,channel) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.recipientId(),r.type(),r.message(),r.entityType(),r.entityId(),r.channel());
  return jdbc.queryForMap("SELECT id,study_id,recipient_id,notification_type,message,channel,delivery_status,created_at FROM study_notifications WHERE id=?",id);
 }
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return jdbc.queryForList("SELECT n.* FROM study_notifications n JOIN app_users u ON u.id=n.recipient_id WHERE n.study_id=? AND lower(u.email)=lower(?) ORDER BY n.created_at DESC",studyId,auth.getName());}
 @PostMapping("/{id}/retry")
 public Map<String,Object> retry(@PathVariable UUID studyId,@PathVariable UUID id,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"ADMIN");
  int n=jdbc.update("UPDATE study_notifications SET delivery_status='PENDING',attempt_count=0,next_attempt_at=now(),last_error=NULL WHERE id=? AND study_id=? AND delivery_status='FAILED'",id,studyId);
  if(n!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Only failed notifications can be retried");
  return jdbc.queryForMap("SELECT id,delivery_status,attempt_count FROM study_notifications WHERE id=?",id);
 }
 @PostMapping("/{id}/read") public Map<String,Object> read(@PathVariable UUID studyId,@PathVariable UUID id,Authentication auth){int n=jdbc.update("UPDATE study_notifications SET read_at=COALESCE(read_at,now()) WHERE id=? AND study_id=? AND recipient_id=(SELECT id FROM app_users WHERE lower(email)=lower(?))",id,studyId,auth.getName());if(n!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Notification not found");return jdbc.queryForMap("SELECT * FROM study_notifications WHERE id=?",id);}
 public record Request(@NotNull UUID recipientId,@NotBlank String type,@NotBlank @Size(max=2000) String message,@NotBlank String channel,String entityType,UUID entityId){}
}