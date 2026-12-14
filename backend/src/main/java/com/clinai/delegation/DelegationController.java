package com.clinai.delegation;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/delegations")
public class DelegationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public DelegationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireSiteAccess(studyId,r.siteId(),a.getName(),"ADMIN");return jdbc.queryForMap("INSERT INTO site_delegations(study_id,site_id,user_id,task_code,task_description,delegated_by,effective_from,effective_to) SELECT ?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?)),?,?,? WHERE EXISTS(SELECT 1 FROM trial_sites WHERE id=? AND study_id=?) RETURNING *",studyId,r.siteId(),r.userId(),r.taskCode(),r.description(),a.getName(),r.from(),r.to(),r.siteId(),studyId);}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID siteId,Authentication a){if(siteId==null){access.requireAccess(studyId,a.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,a.getName(),"READ");}return jdbc.queryForList("SELECT * FROM site_delegations WHERE study_id=? AND (?::uuid IS NULL OR site_id=?) ORDER BY effective_from DESC",studyId,siteId,siteId);}
@PatchMapping("/{id}/revoke") public Map<String,Object> revoke(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){UUID siteId=jdbc.queryForObject("SELECT site_id FROM site_delegations WHERE id=? AND study_id=?",UUID.class,id,studyId);access.requireSiteAccess(studyId,siteId,a.getName(),"ADMIN");jdbc.update("UPDATE site_delegations SET status='REVOKED',effective_to=COALESCE(effective_to,current_date) WHERE id=? AND study_id=?",id,studyId);return jdbc.queryForMap("SELECT * FROM site_delegations WHERE id=? AND study_id=?",id,studyId);}
public record Request(UUID siteId,UUID userId,String taskCode,String description,java.time.LocalDate from,java.time.LocalDate to){}
}
