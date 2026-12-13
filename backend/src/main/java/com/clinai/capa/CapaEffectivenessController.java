package com.clinai.capa;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/capa-effectiveness")
public class CapaEffectivenessController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public CapaEffectivenessController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO capa_effectiveness_checks(study_id,deviation_action_id,check_method,acceptance_criteria,result,evidence_reference,checked_by,follow_up_due) SELECT ?,d.id,?,?,?,?,u.id,? FROM deviation_actions d,app_users u WHERE d.id=? AND d.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.method(),r.criteria(),r.result(),r.evidence(),r.followUp(),r.actionId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam UUID actionId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM capa_effectiveness_checks WHERE study_id=? AND deviation_action_id=? ORDER BY checked_at DESC",studyId,actionId);}
public record Item(UUID actionId,String method,String criteria,String result,String evidence,java.time.LocalDate followUp){}
}
