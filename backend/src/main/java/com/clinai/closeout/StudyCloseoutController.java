package com.clinai.closeout;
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
@RequestMapping("/api/v1/studies/{studyId}/closeout")
public class StudyCloseoutController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public StudyCloseoutController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/checklist") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> item(@PathVariable UUID studyId,@Valid @RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID id=jdbc.queryForObject("INSERT INTO study_closeout_checklists(study_id,checklist_code,title,required) VALUES(?,?,?,?) RETURNING id",UUID.class,studyId,r.code(),r.title(),r.required());audit(studyId,actor(a.getName()),"CLOSEOUT_ITEM_CREATED","CLOSEOUT_ITEM",id,Map.of("code",r.code()));return jdbc.queryForMap("SELECT * FROM study_closeout_checklists WHERE id=?",id);}
 @GetMapping("/checklist") public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_closeout_checklists WHERE study_id=? ORDER BY checklist_code",studyId);}
 @PatchMapping("/checklist/{id}") @Transactional public Map<String,Object> update(@PathVariable UUID studyId,@PathVariable UUID id,@Valid @RequestBody ItemUpdate r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("COMPLETED","WAIVED","PENDING").contains(r.status()))throw bad("Invalid checklist status");if(r.status().equals("WAIVED")&&(r.waiverReason()==null||r.waiverReason().isBlank()))throw bad("Waiver reason is required");UUID actor=actor(a.getName());jdbc.update("UPDATE study_closeout_checklists SET status=?,evidence_reference=?,completed_by=?,completed_at=CASE WHEN ?='COMPLETED' THEN now() ELSE completed_at END,waiver_reason=?,updated_at=now() WHERE id=? AND study_id=?",r.status(),r.evidenceReference(),actor,r.status(),r.waiverReason(),id,studyId);audit(studyId,actor,"CLOSEOUT_ITEM_UPDATED","CLOSEOUT_ITEM",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM study_closeout_checklists WHERE id=? AND study_id=?",id,studyId);}
 @PostMapping("/review") @Transactional public Map<String,Object> review(@PathVariable UUID studyId,@Valid @RequestBody CloseoutReview r,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");if(!Set.of("APPROVED","REJECTED").contains(r.decision()))throw bad("Invalid decision");if(r.decision().equals("APPROVED")&&jdbc.queryForObject("SELECT count(*) FROM study_closeout_checklists WHERE study_id=? AND required=true AND status NOT IN ('COMPLETED','WAIVED')",Integer.class,studyId)>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"Required closeout checklist items remain open");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO study_closeout_reviews(study_id,decision,rationale,reviewed_by) VALUES(?,?,?,?) RETURNING id",UUID.class,studyId,r.decision(),r.rationale(),actor);audit(studyId,actor,"STUDY_CLOSEOUT_REVIEWED","STUDY_CLOSEOUT",id,Map.of("decision",r.decision()));if(r.decision().equals("APPROVED")){int updated=jdbc.update("UPDATE studies SET status='COMPLETED',end_date=COALESCE(end_date,CURRENT_DATE),updated_at=now() WHERE id=? AND status<>'ARCHIVED'",studyId);if(updated!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Study could not be closed");audit(studyId,actor,"STUDY_CLOSED","STUDY",studyId,Map.of("status","COMPLETED"));}return jdbc.queryForMap("SELECT * FROM study_closeout_reviews WHERE id=?",id);}
 public record Item(@NotBlank String code,@NotBlank String title,boolean required){} public record ItemUpdate(@NotBlank String status,String evidenceReference,String waiverReason){} public record CloseoutReview(@NotBlank String decision,@NotBlank String rationale){}

}
