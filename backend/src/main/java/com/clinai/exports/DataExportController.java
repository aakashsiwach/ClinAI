package com.clinai.exports;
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
@RequestMapping("/api/v1/studies/{studyId}/exports")
public class DataExportController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public DataExportController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping @ResponseStatus(HttpStatus.ACCEPTED) @Transactional public Map<String,Object> request(@PathVariable UUID studyId,@Valid @RequestBody ExportRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO data_export_jobs(study_id,export_type,filters_json,requested_by) VALUES(?,?,?::jsonb,?) RETURNING id",UUID.class,studyId,r.type(),r.filtersJson()==null?"{}":r.filtersJson(),actor);audit(studyId,actor,"DATA_EXPORT_REQUESTED","DATA_EXPORT",id,Map.of("type",r.type()));return jdbc.queryForMap("SELECT * FROM data_export_jobs WHERE id=?",id);}
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM data_export_jobs WHERE study_id=? ORDER BY requested_at DESC",studyId);}
 @PatchMapping("/{id}/status") @Transactional public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@Valid @RequestBody ExportStatus r,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");if(!Set.of("PROCESSING","COMPLETED","FAILED","EXPIRED").contains(r.status()))throw bad("Invalid export status");jdbc.update("UPDATE data_export_jobs SET status=?,storage_reference=COALESCE(?,storage_reference),record_count=COALESCE(?,record_count),completed_at=CASE WHEN ? IN ('COMPLETED','FAILED') THEN now() ELSE completed_at END,error_summary=? WHERE id=? AND study_id=?",r.status(),r.storageReference(),r.recordCount(),r.status(),r.errorSummary(),id,studyId);audit(studyId,actor(a.getName()),"DATA_EXPORT_STATUS_CHANGED","DATA_EXPORT",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM data_export_jobs WHERE id=? AND study_id=?",id,studyId);}
 public record ExportRequest(@NotBlank String type,String filtersJson){} public record ExportStatus(@NotBlank String status,String storageReference,Long recordCount,String errorSummary){}

}
