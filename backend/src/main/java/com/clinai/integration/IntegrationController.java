package com.clinai.integration;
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
@RequestMapping("/api/v1/studies/{studyId}/integrations")
public class IntegrationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public IntegrationController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping("/endpoints") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> endpoint(@PathVariable UUID studyId,@Valid @RequestBody EndpointRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");if(!Set.of("FHIR_R4","HL7_V2","CSV","JSON").contains(r.format()))throw bad("Unsupported format");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO integration_endpoints(study_id,integration_code,display_name,endpoint_url,auth_secret_reference,format,created_by) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.code(),r.name(),r.url(),r.secretReference(),r.format(),actor);audit(studyId,actor,"INTEGRATION_ENDPOINT_CREATED","INTEGRATION_ENDPOINT",id,Map.of("code",r.code(),"format",r.format()));return jdbc.queryForMap("SELECT id,study_id,integration_code,display_name,endpoint_url,format,is_active,created_at FROM integration_endpoints WHERE id=?",id);}
 @GetMapping("/endpoints") public List<Map<String,Object>> endpoints(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT id,study_id,integration_code,display_name,endpoint_url,format,is_active,created_at FROM integration_endpoints WHERE study_id=?",studyId);}
 @PostMapping("/messages") @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> message(@PathVariable UUID studyId,@Valid @RequestBody MessageRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");if(jdbc.queryForObject("SELECT count(*) FROM integration_endpoints WHERE id=? AND study_id=?",Integer.class,r.endpointId(),studyId)!=1)throw bad("Integration endpoint not found in study");UUID id=jdbc.queryForObject("INSERT INTO integration_messages(study_id,endpoint_id,direction,message_type,status,correlation_id,payload_hash) VALUES(?,?,?,?,'RECEIVED',?,?) RETURNING id",UUID.class,studyId,r.endpointId(),r.direction(),r.messageType(),r.correlationId(),r.payloadHash());audit(studyId,actor(a.getName()),"INTEGRATION_MESSAGE_RECORDED","INTEGRATION_MESSAGE",id,Map.of("direction",r.direction()));return jdbc.queryForMap("SELECT * FROM integration_messages WHERE id=?",id);}
 @GetMapping("/messages") public List<Map<String,Object>> messages(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM integration_messages WHERE study_id=? ORDER BY created_at DESC",studyId);}
 public record EndpointRequest(@NotBlank String code,@NotBlank String name,@NotBlank String url,String secretReference,@NotBlank String format){} public record MessageRequest(@NotNull UUID endpointId,@NotBlank String direction,@NotBlank String messageType,@NotNull UUID correlationId,@NotBlank @Size(min=64,max=64) String payloadHash){}

}
