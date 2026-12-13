package com.clinai.deviationimpact;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/deviation-impact")
public class DeviationImpactController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public DeviationImpactController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO deviation_impact_assessments(study_id,deviation_id,impact_category,impact_level,assessment,rationale,assessed_by) SELECT ?,d.id,?,?,?,?,u.id FROM protocol_deviations d,app_users u WHERE d.id=? AND d.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.category(),r.level(),r.assessment(),r.rationale(),r.deviationId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam UUID deviationId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM deviation_impact_assessments WHERE study_id=? AND deviation_id=? ORDER BY assessed_at DESC",studyId,deviationId);}
public record Request(UUID deviationId,String category,String level,String assessment,String rationale){}
}
