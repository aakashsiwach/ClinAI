package com.clinai.screening;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/screening")
public class ParticipantScreeningController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public ParticipantScreeningController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){access.requireAccess(studyId,a.getName(),"EDIT");return jdbc.queryForMap("INSERT INTO participant_screening_logs(study_id,participant_id,screening_number,screened_on,outcome,reason,assessed_by) SELECT ?,p.id,?,?,?,?,u.id FROM participants p,app_users u WHERE p.id=? AND p.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.number(),r.date(),r.outcome(),r.reason(),r.participantId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){access.requireAccess(studyId,a.getName(),"READ");return jdbc.queryForList("SELECT * FROM participant_screening_logs WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?) ORDER BY screened_on DESC",studyId,participantId,participantId);}
public record Item(UUID participantId,String number,java.time.LocalDate date,String outcome,String reason){}
}
