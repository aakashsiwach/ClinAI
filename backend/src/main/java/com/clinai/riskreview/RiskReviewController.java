package com.clinai.riskreview;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/risk-reviews")
public class RiskReviewController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public RiskReviewController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> review(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO risk_review_actions(study_id,signal_code,entity_type,entity_id,assessment,rationale,action_owner,due_date,reviewed_by) VALUES(?,?,?,?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.signalCode(),r.entityType(),r.entityId(),r.assessment(),r.rationale(),r.owner(),r.dueDate(),a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) String status,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM risk_review_actions WHERE study_id=? AND (?::text IS NULL OR status=?) ORDER BY reviewed_at DESC",studyId,status,status);}
@PatchMapping("/{id}/status") public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");if(!Set.of("OPEN","IN_PROGRESS","COMPLETED","CANCELLED").contains(r.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);jdbc.update("UPDATE risk_review_actions SET status=?,completed_at=CASE WHEN ?='COMPLETED' THEN now() ELSE completed_at END WHERE id=? AND study_id=?",r.status(),r.status(),id,studyId);return jdbc.queryForMap("SELECT * FROM risk_review_actions WHERE id=? AND study_id=?",id,studyId);}
public record Request(String signalCode,String entityType,UUID entityId,String assessment,String rationale,UUID owner,java.time.LocalDate dueDate){} public record Decision(String status){}
}
