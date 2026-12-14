package com.clinai.epro;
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
@RequestMapping("/api/v1/studies/{studyId}/epro")
public class EproController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public EproController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/questionnaires") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> create(@PathVariable UUID studyId,@Valid @RequestBody Questionnaire r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO epro_questionnaires(study_id,questionnaire_code,name,version,definition_json,created_by) VALUES(?,?,?,?,?::jsonb,?) RETURNING id",UUID.class,studyId,r.code(),r.name(),r.version(),r.definitionJson(),actor);audit(studyId,actor,"EPRO_QUESTIONNAIRE_CREATED","EPRO_QUESTIONNAIRE",id,Map.of("code",r.code()));return jdbc.queryForMap("SELECT * FROM epro_questionnaires WHERE id=?",id);}
 @PatchMapping("/questionnaires/{id}/activate") @Transactional public Map<String,Object> activate(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");jdbc.update("UPDATE epro_questionnaires SET is_active=true WHERE id=? AND study_id=?",id,studyId);audit(studyId,actor(a.getName()),"EPRO_QUESTIONNAIRE_ACTIVATED","EPRO_QUESTIONNAIRE",id,Map.of());return jdbc.queryForMap("SELECT * FROM epro_questionnaires WHERE id=? AND study_id=?",id,studyId);}
 @PostMapping("/responses") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> respond(@PathVariable UUID studyId,@Valid @RequestBody ResponseRequest r,Authentication a){requireParticipantAccess(studyId,r.participantId(),a.getName(),"EDIT");if(jdbc.queryForObject("SELECT count(*) FROM epro_questionnaires WHERE id=? AND study_id=? AND is_active=true",Integer.class,r.questionnaireId(),studyId)!=1)throw bad("Active questionnaire not found");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO epro_responses(study_id,questionnaire_id,participant_id,response_json,submitted_by) VALUES(?,?,?,?::jsonb,?) RETURNING id",UUID.class,studyId,r.questionnaireId(),r.participantId(),r.responseJson(),actor);audit(studyId,actor,"EPRO_RESPONSE_SUBMITTED","EPRO_RESPONSE",id,Map.of("participantId",r.participantId()));return jdbc.queryForMap("SELECT * FROM epro_responses WHERE id=?",id);}
 @GetMapping("/responses") public List<Map<String,Object>> responses(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){if(participantId==null){access.requireAccess(studyId,a.getName(),"READ");}else{requireParticipantAccess(studyId,participantId,a.getName(),"READ");}return jdbc.queryForList("SELECT * FROM epro_responses WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?) ORDER BY submitted_at DESC",studyId,participantId,participantId);}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
 public record Questionnaire(@NotBlank String code,@NotBlank String name,@Min(1) int version,@NotBlank String definitionJson){} public record ResponseRequest(@NotNull UUID questionnaireId,@NotNull UUID participantId,@NotBlank String responseJson){}

}
