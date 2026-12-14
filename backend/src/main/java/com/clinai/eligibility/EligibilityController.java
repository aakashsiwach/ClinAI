package com.clinai.eligibility;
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
@RequestMapping("/api/v1/studies/{studyId}/eligibility")
public class EligibilityController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public EligibilityController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/criteria") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> criterion(@PathVariable UUID studyId,@Valid @RequestBody Criterion r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID id=jdbc.queryForObject("INSERT INTO eligibility_criteria(study_id,criterion_code,criterion_type,description,version) VALUES(?,?,?,?,?) RETURNING id",UUID.class,studyId,r.code(),r.type(),r.description(),r.version());audit(studyId,actor(a.getName()),"ELIGIBILITY_CRITERION_CREATED","ELIGIBILITY_CRITERION",id,Map.of("code",r.code()));return jdbc.queryForMap("SELECT * FROM eligibility_criteria WHERE id=?",id);}
 @PostMapping("/assessments") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> assess(@PathVariable UUID studyId,@Valid @RequestBody Assessment r,Authentication a){requireParticipantAccess(studyId,r.participantId(),a.getName(),"REVIEW");if(!Set.of("MET","NOT_MET","UNKNOWN","NOT_APPLICABLE").contains(r.assessment()))throw bad("Invalid assessment");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO eligibility_assessments(study_id,participant_id,criterion_id,assessment,rationale,assessed_by) VALUES(?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.participantId(),r.criterionId(),r.assessment(),r.rationale(),actor);audit(studyId,actor,"ELIGIBILITY_ASSESSED","ELIGIBILITY_ASSESSMENT",id,Map.of("assessment",r.assessment()));return jdbc.queryForMap("SELECT * FROM eligibility_assessments WHERE id=?",id);}
 @GetMapping("/participants/{participantId}") public List<Map<String,Object>> list(@PathVariable UUID studyId,@PathVariable UUID participantId,Authentication a){requireParticipantAccess(studyId,participantId,a.getName(),"READ");return jdbc.queryForList("SELECT ea.*,ec.criterion_code,ec.criterion_type,ec.description FROM eligibility_assessments ea JOIN eligibility_criteria ec ON ec.id=ea.criterion_id AND ec.study_id=ea.study_id WHERE ea.study_id=? AND ea.participant_id=? ORDER BY ea.assessed_at DESC",studyId,participantId);}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
 public record Criterion(@NotBlank String code,@NotBlank String type,@NotBlank String description,@Min(1) int version){} public record Assessment(@NotNull UUID participantId,@NotNull UUID criterionId,@NotBlank String assessment,@NotBlank String rationale){}

}
