package com.clinai.qualitybatch;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/data-quality-reviews")
public class DataQualityReviewController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public DataQualityReviewController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping("/batches") @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> batch(@PathVariable UUID studyId,@RequestBody Batch r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO data_quality_review_batches(study_id,batch_code,description,opened_by) VALUES(?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.code(),r.description(),a.getName());}
@PostMapping("/batches/{batchId}/items") @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> item(@PathVariable UUID studyId,@PathVariable UUID batchId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO data_quality_review_items(batch_id,entity_type,entity_id,issue_code,description) SELECT id,?,?,?,? FROM data_quality_review_batches WHERE id=? AND study_id=? RETURNING *",r.entityType(),r.entityId(),r.code(),r.description(),batchId,studyId);}
@GetMapping("/batches") public List<Map<String,Object>> batches(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM data_quality_review_batches WHERE study_id=? ORDER BY opened_at DESC",studyId);}
@PatchMapping("/items/{id}") public Map<String,Object> resolve(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Resolution r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("RESOLVED","ACCEPTED_RISK","OPEN").contains(r.status()))throw bad();jdbc.update("UPDATE data_quality_review_items i SET status=?,resolution_note=?,resolved_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),resolved_at=CASE WHEN ?='OPEN' THEN NULL ELSE now() END FROM data_quality_review_batches b WHERE i.batch_id=b.id AND b.study_id=? AND i.id=?",r.status(),r.note(),a.getName(),r.status(),studyId,id);return jdbc.queryForMap("SELECT i.* FROM data_quality_review_items i JOIN data_quality_review_batches b ON b.id=i.batch_id WHERE i.id=? AND b.study_id=?",id,studyId);}
public record Batch(String code,String description){} public record Item(String entityType,UUID entityId,String code,String description){} public record Resolution(String status,String note){}
}
