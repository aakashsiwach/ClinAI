package com.clinai.escalation;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/monitoring-escalations")
public class MonitoringEscalationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public MonitoringEscalationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO monitoring_action_escalations(study_id,monitoring_action_id,escalation_level,reason,assigned_to,due_date,escalated_by) SELECT ?,m.id,?,?,?,?,u.id FROM monitoring_actions m,app_users u WHERE m.id=? AND m.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.level(),r.reason(),r.assignee(),r.dueDate(),r.actionId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM monitoring_action_escalations WHERE study_id=? ORDER BY escalated_at DESC",studyId);}
@PatchMapping("/{id}/status") public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("ACKNOWLEDGED","RESOLVED").contains(r.status()))throw bad();jdbc.update("UPDATE monitoring_action_escalations SET status=?,resolved_at=CASE WHEN ?='RESOLVED' THEN now() ELSE resolved_at END WHERE id=? AND study_id=?",r.status(),r.status(),id,studyId);return jdbc.queryForMap("SELECT * FROM monitoring_action_escalations WHERE id=? AND study_id=?",id,studyId);}
public record Item(UUID actionId,String level,String reason,UUID assignee,java.time.LocalDate dueDate){} public record Decision(String status){}
}
