package com.clinai.exports;

import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/exports")
public class DataExportController {
 private static final Set<String> TYPES=Set.of("PARTICIPANTS","ECRF_SUBMISSIONS","LAB_RESULTS","SAFETY_EVENTS");
 private final JdbcTemplate jdbc;private final StudyAccessService access;private final ObjectMapper mapper;private final EncryptedArtifactStore store;
 public DataExportController(JdbcTemplate j,StudyAccessService a,ObjectMapper m,EncryptedArtifactStore s){jdbc=j;access=a;mapper=m;store=s;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 @PostMapping @ResponseStatus(HttpStatus.ACCEPTED)
 public Map<String,Object> request(@PathVariable UUID studyId,@Valid @RequestBody ExportRequest r,Authentication a){
  access.requireAccess(studyId,a.getName(),"REVIEW");
  if(!TYPES.contains(r.type()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported export type");
  String filters=r.filtersJson()==null?"{}":r.filtersJson();try{JsonNode n=mapper.readTree(filters);if(!n.isObject()||n.size()>1||(!n.isEmpty()&&!n.has("participantCode")))throw new IllegalArgumentException();if(n.has("participantCode")&&!n.get("participantCode").isTextual())throw new IllegalArgumentException();}catch(Exception e){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"filtersJson supports only an optional participantCode string");}
  UUID user=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO data_export_jobs(study_id,export_type,filters_json,requested_by,expires_at) VALUES(?,?,?::jsonb,?,now()+interval '24 hours') RETURNING id",UUID.class,studyId,r.type(),filters,user);
  audit(studyId,user,"DATA_EXPORT_REQUESTED",id,Map.of("type",r.type()));
  return jdbc.queryForMap("SELECT id,study_id,export_type,status,requested_at,expires_at FROM data_export_jobs WHERE id=?",id);
 }
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT id,study_id,export_type,status,record_count,requested_at,completed_at,expires_at,error_summary FROM data_export_jobs WHERE study_id=? ORDER BY requested_at DESC",studyId);}
 @GetMapping("/{id}/download")
 public ResponseEntity<byte[]> download(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){
  access.requireAccess(studyId,a.getName(),"REVIEW");
  Map<String,Object> job;try{job=jdbc.queryForMap("SELECT * FROM data_export_jobs WHERE id=? AND study_id=?",id,studyId);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Export not found");}
  UUID requester=(UUID)job.get("requested_by");if(!requester.equals(actor(a.getName())))access.requireAccess(studyId,a.getName(),"ADMIN");
  if(!"COMPLETED".equals(job.get("status"))||job.get("storage_reference")==null)throw new ResponseStatusException(HttpStatus.CONFLICT,"Export is not ready");
  if(Boolean.TRUE.equals(jdbc.queryForObject("SELECT expires_at<=now() FROM data_export_jobs WHERE id=?",Boolean.class,id)))throw new ResponseStatusException(HttpStatus.GONE,"Export has expired");
  byte[] bytes=store.read((String)job.get("storage_reference"));String actualHash;try{actualHash=java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));}catch(Exception e){throw new IllegalStateException(e);}if(!actualHash.equalsIgnoreCase(Objects.toString(job.get("artifact_sha256"),"")))throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,"Export integrity verification failed");
  jdbc.update("UPDATE data_export_jobs SET download_count=download_count+1 WHERE id=?",id);
  audit(studyId,actor(a.getName()),"DATA_EXPORT_DOWNLOADED",id,Map.of("sha256",Objects.toString(job.get("artifact_sha256"),"")));
  return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv"))
   .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=clinai-export-"+id+".csv")
   .header("Cache-Control","no-store, private").header("X-Content-Type-Options","nosniff").body(bytes);
 }
 private void audit(UUID study,UUID user,String action,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'DATA_EXPORT',?,?::jsonb)",study,user,action,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Export audit write failed",e);}}
 public record ExportRequest(@NotBlank String type,@Size(max=2000) String filtersJson){}
}
