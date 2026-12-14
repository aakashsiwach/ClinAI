package com.clinai.lab;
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
@RequestMapping("/api/v1/studies/{studyId}/laboratory")
public class LaboratoryController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public LaboratoryController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/tests") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> addTest(@PathVariable UUID studyId,@Valid @RequestBody TestRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID id=jdbc.queryForObject("INSERT INTO laboratory_tests(study_id,test_code,name,unit) VALUES(?,?,?,?) RETURNING id",UUID.class,studyId,r.code(),r.name(),r.unit());audit(studyId,actor(a.getName()),"LAB_TEST_CREATED","LAB_TEST",id,Map.of("code",r.code()));return jdbc.queryForMap("SELECT * FROM laboratory_tests WHERE id=?",id);}
 @PostMapping("/results") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> result(@PathVariable UUID studyId,@Valid @RequestBody ResultRequest r,Authentication a){requireParticipantAccess(studyId,r.participantId(),a.getName(),"EDIT");if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND study_id=?",Integer.class,r.participantId(),studyId)!=1)throw bad("Participant not found");UUID id=jdbc.queryForObject("INSERT INTO laboratory_results(study_id,test_id,participant_id,visit_id,collection_at,result_value,result_text,result_unit,reference_low,reference_high,abnormal_flag) VALUES(?,?,?,?,?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.testId(),r.participantId(),r.visitId(),r.collectionAt(),r.value(),r.text(),r.unit(),r.low(),r.high(),r.flag());audit(studyId,actor(a.getName()),"LAB_RESULT_RECORDED","LAB_RESULT",id,Map.of("participantId",r.participantId()));return jdbc.queryForMap("SELECT * FROM laboratory_results WHERE id=?",id);}
 @GetMapping("/results") public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){if(participantId==null){access.requireAccess(studyId,a.getName(),"READ");}else{requireParticipantAccess(studyId,participantId,a.getName(),"READ");}return jdbc.queryForList("SELECT r.*,t.test_code,t.name test_name FROM laboratory_results r JOIN laboratory_tests t ON t.id=r.test_id AND t.study_id=r.study_id WHERE r.study_id=? AND (?::uuid IS NULL OR r.participant_id=?) ORDER BY r.reported_at DESC",studyId,participantId,participantId);}
 @PatchMapping("/results/{id}/review") @Transactional public Map<String,Object> review(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Review r,Authentication a){requireResultAccess(studyId,id,a.getName(),"REVIEW");if(!Set.of("REVIEWED","QUERIED","CANCELLED").contains(r.status()))throw bad("Invalid status");UUID actor=actor(a.getName());jdbc.update("UPDATE laboratory_results SET status=?,reviewed_by=?,reviewed_at=now() WHERE id=? AND study_id=?",r.status(),actor,id,studyId);audit(studyId,actor,"LAB_RESULT_REVIEWED","LAB_RESULT",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM laboratory_results WHERE id=? AND study_id=?",id,studyId);}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
 private void requireResultAccess(UUID study,UUID result,String email,String level){UUID participant=jdbc.query("SELECT participant_id FROM laboratory_results WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,result,study);if(participant==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Laboratory result not found");requireParticipantAccess(study,participant,email,level);}
 public record TestRequest(@NotBlank String code,@NotBlank String name,String unit){} public record ResultRequest(@NotNull UUID testId,@NotNull UUID participantId,UUID visitId,java.time.OffsetDateTime collectionAt,java.math.BigDecimal value,String text,String unit,java.math.BigDecimal low,java.math.BigDecimal high,String flag){} public record Review(String status){}

}
