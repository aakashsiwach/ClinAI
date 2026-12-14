package com.clinai.discontinuation;
import com.clinai.security.StudyAccessService;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/discontinuations")
public class ParticipantDiscontinuationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 public ParticipantDiscontinuationController(JdbcTemplate jdbc,StudyAccessService access){this.jdbc=jdbc;this.access=access;}
 private ResponseStatusException bad(){return new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid status or request");}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) public Map<String,Object> create(@PathVariable UUID studyId,@RequestBody Item r,Authentication a){requireParticipantAccess(studyId,r.participantId(),a.getName(),"REVIEW");return jdbc.queryForMap("INSERT INTO participant_discontinuations(study_id,participant_id,discontinuation_date,category,reason,follow_up_required,recorded_by) SELECT ?,p.id,?,?,?,?,u.id FROM participants p,app_users u WHERE p.id=? AND p.study_id=? AND lower(u.email)=lower(?) RETURNING *",studyId,r.date(),r.category(),r.reason(),r.followUp(),r.participantId(),studyId,a.getName());}
@GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){if(participantId==null){access.requireAccess(studyId,a.getName(),"READ");}else{requireParticipantAccess(studyId,participantId,a.getName(),"READ");}return jdbc.queryForList("SELECT * FROM participant_discontinuations WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?) ORDER BY discontinuation_date DESC",studyId,participantId,participantId);}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
public record Item(UUID participantId,java.time.LocalDate date,String category,String reason,boolean followUp){}
}
