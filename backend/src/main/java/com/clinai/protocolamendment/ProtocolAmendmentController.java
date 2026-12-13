package com.clinai.protocolamendment;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/protocol-amendments")
public class ProtocolAmendmentController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public ProtocolAmendmentController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Request r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO protocol_amendments(study_id,amendment_number,version,title,summary,submitted_on,document_reference,created_by) VALUES(?,?,?,?,?,?,?,(SELECT id FROM app_users WHERE lower(email)=lower(?))) RETURNING *",studyId,r.number(),r.version(),r.title(),r.summary(),r.submittedOn(),r.documentReference(),a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM protocol_amendments WHERE study_id=? ORDER BY submitted_on DESC NULLS LAST",studyId);}
@PostMapping("/{id}/decision") public Map<String,Object> decide(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Decision r,Authentication a){access.requireAccess(studyId,a.getName(),"REVIEW");if(!Set.of("APPROVED","REJECTED").contains(r.status()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST);jdbc.update("UPDATE protocol_amendments SET status=?,effective_on=?,reviewed_by=(SELECT id FROM app_users WHERE lower(email)=lower(?)),reviewed_at=now() WHERE id=? AND study_id=? AND status IN ('DRAFT','SUBMITTED')",r.status(),r.effectiveOn(),a.getName(),id,studyId);return jdbc.queryForMap("SELECT * FROM protocol_amendments WHERE id=? AND study_id=?",id,studyId);}
public record Request(String number,String version,String title,String summary,java.time.LocalDate submittedOn,String documentReference){} public record Decision(String status,java.time.LocalDate effectiveOn){}
}
