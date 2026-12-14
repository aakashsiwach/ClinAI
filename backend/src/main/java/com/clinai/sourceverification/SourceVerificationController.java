package com.clinai.sourceverification;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/source-verification")
public class SourceVerificationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public SourceVerificationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireSiteAccess(studyId,r.siteId(),a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO source_verifications(study_id,site_id,participant_id,source_item,source_reference,verification_status,reviewer_id,notes) SELECT ?,?,?,?,?,?,u.id,? FROM app_users u WHERE lower(u.email)=lower(?) AND EXISTS(SELECT 1 FROM participants p WHERE p.id=? AND p.study_id=? AND p.site_id=?) RETURNING *",studyId,r.siteId(),r.participantId(),r.item(),r.reference(),r.status(),r.notes(),a.getName(),r.participantId(),studyId,r.siteId());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){if(participantId==null){access.requireAccess(studyId,a.getName(),"READ");}else{UUID siteId=jdbc.queryForObject("SELECT site_id FROM participants WHERE id=? AND study_id=?",UUID.class,participantId,studyId);access.requireSiteAccess(studyId,siteId,a.getName(),"READ");}return jdbc.queryForList("SELECT * FROM source_verifications WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?) ORDER BY reviewed_at DESC",studyId,participantId,participantId);}
public record Request(UUID siteId,UUID participantId,String item,String reference,String status,String notes){}
}
