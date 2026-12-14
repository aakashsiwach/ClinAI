package com.clinai.visitwindow;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/visit-windows")
public class VisitWindowController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public VisitWindowController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> assess(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){requireVisitAccess(studyId,r.visitId(),a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO visit_window_assessments(study_id,visit_id,planned_date,actual_date,window_start,window_end,outcome,rationale,assessed_by) SELECT ?,v.id,v.scheduled_on,?,?,?,?,?,u.id FROM participant_visits v,app_users u WHERE v.id=? AND v.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.actual(),r.start(),r.end(),r.outcome(),r.rationale(),r.visitId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam UUID visitId,Authentication a){requireVisitAccess(studyId,visitId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM visit_window_assessments WHERE study_id=? AND visit_id=? ORDER BY assessed_at DESC",studyId,visitId);}
 private void requireVisitAccess(UUID studyId,UUID visitId,String email,String level){UUID siteId=jdbc.query("SELECT p.site_id FROM participant_visits v JOIN participants p ON p.id=v.participant_id AND p.study_id=v.study_id WHERE v.id=? AND v.study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,visitId,studyId);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Visit not found");access.requireSiteAccess(studyId,siteId,email,level);}
 public record Item(UUID visitId,java.time.LocalDate actual,java.time.LocalDate start,java.time.LocalDate end,String outcome,String rationale){}
}
