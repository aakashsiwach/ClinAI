package com.clinai.training;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/training")
public class TrainingController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public TrainingController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO study_training_records(study_id,user_id,training_code,title,completed_on,expires_on,certificate_reference) VALUES(?,?,?,?,?,?,?) RETURNING *",studyId,r.userId(),r.code(),r.title(),r.completedOn(),r.expiresOn(),r.certificate());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID userId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM study_training_records WHERE study_id=? AND (?::uuid IS NULL OR user_id=?) ORDER BY completed_on DESC",studyId,userId,userId);}
@PatchMapping("/{id}/verify") public Map<String,Object> verify(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("VERIFIED","REJECTED").contains(r.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);jdbc.update("UPDATE study_training_records SET status=?,verified_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)) WHERE id=? AND study_id=?",r.status(),a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM study_training_records WHERE id=? AND study_id=?",id,studyId);}
public record Request(UUID userId,String code,String title,java.time.LocalDate completedOn,java.time.LocalDate expiresOn,String certificate){} public record Decision(String status){}
}
