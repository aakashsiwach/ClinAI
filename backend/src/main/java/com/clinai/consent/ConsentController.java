package com.clinai.consent;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/consent")
public class ConsentController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public ConsentController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping("/forms") @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> form(@PathVariable UUID studyId,@RequestBody Form r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO consent_forms(study_id,form_code,version,title,language) VALUES(?,?,?,?,?) RETURNING *",studyId,r.code(),r.version(),r.title(),r.language());}
@PatchMapping("/forms/{formId}/status") public Map<String,Object> formStatus(@PathVariable UUID studyId,@PathVariable UUID formId,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("APPROVED","RETIRED").contains(r.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);jdbc.update("UPDATE consent_forms SET status=? WHERE id=? AND study_id=?",r.status(),formId,studyId);return jdbc.queryForMap("SELECT * FROM consent_forms WHERE id=? AND study_id=?",formId,studyId);}
@GetMapping("/forms") public List<Map<String,Object>> forms(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM consent_forms WHERE study_id=? ORDER BY form_code,version DESC",studyId);}
@PostMapping("/participants/{participantId}") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> record(@PathVariable UUID studyId,@PathVariable UUID participantId,@RequestBody Consent r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND study_id=?",Integer.class,participantId,studyId)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND);return jdbc.queryForMap("INSERT INTO participant_consents(study_id,participant_id,consent_form_id,status,signed_at,recorded_by,reason) SELECT ?,?,id,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),? FROM consent_forms WHERE id=? AND study_id=? AND status='APPROVED' RETURNING *",studyId,participantId,r.status(),r.signedAt(),a.getName(),r.reason(),r.formId(),studyId);}
@GetMapping("/participants/{participantId}") public List<Map<String,Object>> history(@PathVariable UUID studyId,@PathVariable UUID participantId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM participant_consents WHERE study_id=? AND participant_id=? ORDER BY signed_at DESC",studyId,participantId);}
public record Form(String code,String version,String title,String language){} public record Decision(String status){} public record Consent(UUID formId,String status,java.time.OffsetDateTime signedAt,String reason){}
}
