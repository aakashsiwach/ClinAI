package com.clinai.visits;
import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/visit-schedule")
public class VisitScheduleController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public VisitScheduleController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/{visitId}/reschedule") @Transactional public Map<String,Object> reschedule(@PathVariable UUID studyId,@PathVariable UUID visitId,@Valid @RequestBody Change r,Authentication a){requireVisitAccess(studyId,visitId,a.getName(),"EDIT");Map<String,Object> old;try{old=jdbc.queryForMap("SELECT * FROM participant_visits WHERE id=? AND study_id=?",visitId,studyId);}catch(Exception e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Visit not found");}if(!"SCHEDULED".equals(String.valueOf(old.get("status"))))throw new ResponseStatusException(HttpStatus.CONFLICT,"Only scheduled visits can be rescheduled");java.time.LocalDate previous=(java.time.LocalDate)old.get("scheduled_on");UUID actor=actor(a.getName());jdbc.update("UPDATE participant_visits SET scheduled_on=?,updated_at=now() WHERE id=? AND study_id=?",r.newDate(),visitId,studyId);jdbc.update("INSERT INTO visit_schedule_changes(study_id,visit_id,previous_date,new_date,reason,changed_by) VALUES(?,?,?,?,?,?)",studyId,visitId,previous,r.newDate(),r.reason(),actor);audit(studyId,actor,"VISIT_RESCHEDULED","PARTICIPANT_VISIT",visitId,Map.of("newDate",r.newDate().toString(),"reason",r.reason()));return jdbc.queryForMap("SELECT * FROM participant_visits WHERE id=?",visitId);}
 @GetMapping("/{visitId}/history") public List<Map<String,Object>> history(@PathVariable UUID studyId,@PathVariable UUID visitId,Authentication a){requireVisitAccess(studyId,visitId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM visit_schedule_changes WHERE study_id=? AND visit_id=? ORDER BY changed_at DESC",studyId,visitId);}
 private void requireVisitAccess(UUID studyId,UUID visitId,String email,String level){UUID siteId=jdbc.query("SELECT p.site_id FROM participant_visits v JOIN participants p ON p.id=v.participant_id AND p.study_id=v.study_id WHERE v.id=? AND v.study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,visitId,studyId);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Visit not found");access.requireSiteAccess(studyId,siteId,email,level);}
 public record Change(@NotNull java.time.LocalDate newDate,@NotBlank String reason){}

}
