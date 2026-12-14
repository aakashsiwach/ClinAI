package com.clinai.integration;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.net.URI;
import java.security.MessageDigest;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/integrations")
public class IntegrationController {
 private final JdbcTemplate jdbc;private final StudyAccessService access;private final ObjectMapper mapper;
 public IntegrationController(JdbcTemplate j,StudyAccessService a,ObjectMapper m){jdbc=j;access=a;mapper=m;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 @PostMapping("/endpoints") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> endpoint(@PathVariable UUID studyId,@Valid @RequestBody EndpointRequest r,Authentication a){
  access.requireAccess(studyId,a.getName(),"ADMIN");URI uri=parseHttps(r.url());
  if(!Set.of("FHIR_R4","HL7_V2","CSV","JSON").contains(r.format()))throw bad("Unsupported format");
  UUID user=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO integration_endpoints(study_id,integration_code,display_name,endpoint_url,auth_secret_reference,format,created_by) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.code(),r.name(),uri.toString(),r.secretReference(),r.format(),user);
  audit(studyId,user,"INTEGRATION_ENDPOINT_CREATED","INTEGRATION_ENDPOINT",id,Map.of("code",r.code(),"format",r.format()));
  return jdbc.queryForMap("SELECT id,study_id,integration_code,display_name,endpoint_url,format,is_active,created_at FROM integration_endpoints WHERE id=?",id);
 }
 @PatchMapping("/endpoints/{id}/activate") @Transactional
 public Map<String,Object> activate(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){
  access.requireAccess(studyId,a.getName(),"ADMIN");int n=jdbc.update("UPDATE integration_endpoints SET is_active=true WHERE id=? AND study_id=?",id,studyId);if(n!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Endpoint not found");
  audit(studyId,actor(a.getName()),"INTEGRATION_ENDPOINT_ACTIVATED","INTEGRATION_ENDPOINT",id,Map.of());return jdbc.queryForMap("SELECT id,study_id,integration_code,display_name,endpoint_url,format,is_active,created_at FROM integration_endpoints WHERE id=?",id);
 }
 @GetMapping("/endpoints") public List<Map<String,Object>> endpoints(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT id,study_id,integration_code,display_name,endpoint_url,format,is_active,created_at FROM integration_endpoints WHERE study_id=?",studyId);}
 @PostMapping("/messages") @ResponseStatus(HttpStatus.ACCEPTED) @Transactional
 public Map<String,Object> message(@PathVariable UUID studyId,@Valid @RequestBody MessageRequest r,Authentication a){
  access.requireAccess(studyId,a.getName(),"EDIT");if(!"OUTBOUND".equals(r.direction()))throw bad("Only outbound messages can be submitted through this API");
  Map<String,Object> endpoint=jdbc.queryForMap("SELECT format FROM integration_endpoints WHERE id=? AND study_id=? AND is_active=true",r.endpointId(),studyId);
  String format=(String)endpoint.get("format");if(!Set.of("JSON","FHIR_R4").contains(format))throw bad("Outbound delivery currently supports JSON and FHIR_R4 only");
  JsonNode payload;try{payload=mapper.readTree(r.payloadJson());if(payload==null||!payload.isObject())throw new IllegalArgumentException();if("FHIR_R4".equals(format)&&!payload.hasNonNull("resourceType"))throw new IllegalArgumentException();}catch(Exception e){throw bad("payloadJson must be a valid JSON object; FHIR_R4 requires resourceType");}
  String canonical=jdbc.queryForObject("SELECT ?::jsonb::text",String.class,r.payloadJson());String hash;try{hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(java.nio.charset.StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}
  UUID id=jdbc.queryForObject("INSERT INTO integration_messages(study_id,endpoint_id,direction,message_type,status,correlation_id,payload_hash,payload_json,next_attempt_at) VALUES(?,?, 'OUTBOUND',?,'QUEUED',?,?,?::jsonb,now()) RETURNING id",UUID.class,studyId,r.endpointId(),r.messageType(),r.correlationId(),hash,r.payloadJson());
  audit(studyId,actor(a.getName()),"INTEGRATION_MESSAGE_QUEUED","INTEGRATION_MESSAGE",id,Map.of("direction","OUTBOUND","payloadHash",hash));
  return jdbc.queryForMap("SELECT id,study_id,endpoint_id,direction,message_type,status,correlation_id,payload_hash,created_at FROM integration_messages WHERE id=?",id);
 }
 @PostMapping("/messages/{id}/retry") @Transactional
 public Map<String,Object> retry(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){
  access.requireAccess(studyId,a.getName(),"ADMIN");
  int n=jdbc.update("UPDATE integration_messages SET status='QUEUED',attempt_count=0,next_attempt_at=now(),error_summary=NULL,processed_at=NULL WHERE id=? AND study_id=? AND direction='OUTBOUND' AND status='FAILED'",id,studyId);
  if(n!=1)throw new ResponseStatusException(HttpStatus.CONFLICT,"Only failed outbound messages can be retried");
  audit(studyId,actor(a.getName()),"INTEGRATION_MESSAGE_REQUEUED","INTEGRATION_MESSAGE",id,Map.of());
  return jdbc.queryForMap("SELECT id,status,attempt_count,next_attempt_at FROM integration_messages WHERE id=?",id);
 }
 @GetMapping("/messages") public List<Map<String,Object>> messages(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT id,study_id,endpoint_id,direction,message_type,status,correlation_id,payload_hash,error_summary,attempt_count,created_at,processed_at FROM integration_messages WHERE study_id=? ORDER BY created_at DESC",studyId);}
 private URI parseHttps(String raw){try{URI u=URI.create(raw);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getFragment()!=null)throw new IllegalArgumentException();return u;}catch(Exception e){throw bad("Integration endpoint must be an HTTPS URL without userinfo or fragment");}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record EndpointRequest(@NotBlank String code,@NotBlank String name,@NotBlank String url,String secretReference,@NotBlank String format){}
 public record MessageRequest(@NotNull UUID endpointId,@NotBlank String direction,@NotBlank String messageType,@NotNull UUID correlationId,@NotBlank @Size(max=1000000) String payloadJson){}
}
