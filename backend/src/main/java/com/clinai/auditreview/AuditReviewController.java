package com.clinai.auditreview;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/audit-reviews")
public class AuditReviewController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public AuditReviewController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> attest(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO audit_review_attestations(study_id,period_start,period_end,review_scope,events_reviewed,exceptions_found,exception_summary,reviewed_by) VALUES(?,?,?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.start(),r.end(),r.scope(),r.count(),r.exceptions(),r.summary(),a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM audit_review_attestations WHERE study_id=? ORDER BY attested_at DESC",studyId);}
public record Item(java.time.OffsetDateTime start,java.time.OffsetDateTime end,String scope,long count,boolean exceptions,String summary){}
}
