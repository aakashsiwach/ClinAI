package com.clinai.safetyreconciliation;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/safety-reconciliation")
public class SafetyReconciliationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public SafetyReconciliationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO safety_reconciliation_records(study_id,event_id,source_system,source_reference,comparison_status,discrepancy_details,reconciled_by) SELECT ?,e.id,?,?,?,?,u.id FROM safety_events e,app_users u WHERE e.id=? AND e.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.source(),r.reference(),r.status(),r.details(),r.eventId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam UUID eventId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM safety_reconciliation_records WHERE study_id=? AND event_id=? ORDER BY reconciled_at DESC",studyId,eventId);}
public record Item(UUID eventId,String source,String reference,String status,String details){}
}
