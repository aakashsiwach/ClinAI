package com.clinai.documents;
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
@RequestMapping("/api/v1/studies/{studyId}/documents")
public class StudyDocumentController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public StudyDocumentController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> add(@PathVariable UUID studyId,@Valid @RequestBody DocumentRequest r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO study_documents(study_id,document_type,title,version,storage_reference,checksum_sha256,effective_date,uploaded_by) VALUES(?,?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.type(),r.title(),r.version(),r.storageReference(),r.checksum(),r.effectiveDate(),actor);audit(studyId,actor,"STUDY_DOCUMENT_REGISTERED","STUDY_DOCUMENT",id,Map.of("title",r.title(),"version",r.version()));return jdbc.queryForMap("SELECT * FROM study_documents WHERE id=?",id);}
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) String status,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_documents WHERE study_id=? AND (?::text IS NULL OR status=?) ORDER BY created_at DESC",studyId,status,status);}
 @PatchMapping("/{id}/status") @Transactional public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Status r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("IN_REVIEW","APPROVED","SUPERSEDED","ARCHIVED").contains(r.status()))throw bad("Invalid status");jdbc.update("UPDATE study_documents SET status=? WHERE id=? AND study_id=?",r.status(),id,studyId);audit(studyId,actor(a.getName()),"STUDY_DOCUMENT_STATUS_CHANGED","STUDY_DOCUMENT",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM study_documents WHERE id=? AND study_id=?",id,studyId);}
 public record DocumentRequest(@NotBlank String type,@NotBlank String title,@NotBlank String version,@NotBlank String storageReference,@Size(min=64,max=64) String checksum,java.time.LocalDate effectiveDate){} public record Status(String status){}

}
