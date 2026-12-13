package com.clinai.datafreeze;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/data-freezes")
public class DataFreezeController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public DataFreezeController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> request(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO study_data_freezes(study_id,freeze_scope,scope_id,reason,requested_by) VALUES(?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.scope(),r.scopeId(),r.reason(),a.getName());}
@PostMapping("/{id}/decision") public Map<String,Object> decide(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");if(!Set.of("APPROVED","REJECTED").contains(r.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);jdbc.update("UPDATE study_data_freezes SET status=?,reviewed_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),reviewed_at=now() WHERE id=? AND study_id=? AND status='REQUESTED'",r.status(),a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM study_data_freezes WHERE id=? AND study_id=?",id,studyId);}
@PostMapping("/{id}/release") public Map<String,Object> release(@PathVariable UUID studyId,@PathVariable UUID id,Authentication a){access.requireAccess(studyId,a.getName(),"ADMIN");jdbc.update("UPDATE study_data_freezes SET status='RELEASED',released_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),released_at=now() WHERE id=? AND study_id=? AND status='APPROVED'",a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM study_data_freezes WHERE id=? AND study_id=?",id,studyId);}
public record Request(String scope,UUID scopeId,String reason){} public record Decision(String status){}
}
