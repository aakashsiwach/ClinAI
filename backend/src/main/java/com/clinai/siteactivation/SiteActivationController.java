package com.clinai.siteactivation;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/site-activation")
public class SiteActivationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public SiteActivationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> add(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO site_activation_checklists(study_id,site_id,item_code,title,required) SELECT ?,id,?,?,? FROM trial_sites WHERE id=? AND study_id=? RETURNING *",studyId,r.code(),r.title(),r.required(),r.siteId(),studyId);}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam UUID siteId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM site_activation_checklists WHERE study_id=? AND site_id=? ORDER BY item_code",studyId,siteId);}
@PatchMapping("/{id}") public Map<String,Object> update(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Update r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("COMPLETED","WAIVED","PENDING").contains(r.status()))throw bad();if("WAIVED".equals(r.status())&&(r.reason()==null||r.reason().isBlank()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Waiver reason required");jdbc.update("UPDATE site_activation_checklists SET status=?,evidence_reference=?,waiver_reason=?,updated_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),updated_at=now() WHERE id=? AND study_id=?",r.status(),r.evidence(),r.reason(),a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM site_activation_checklists WHERE id=? AND study_id=?",id,studyId);}
public record Item(UUID siteId,String code,String title,boolean required){} public record Update(String status,String evidence,String reason){}
}
