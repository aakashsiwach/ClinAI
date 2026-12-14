package com.clinai.conmed;
import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;
@RestController
@RequestMapping("/api/v1/studies/{studyId}/concomitant-medications")
public class ConcomitantMedicationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public ConcomitantMedicationController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,String entity,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,action,entity,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional public Map<String,Object> create(@PathVariable UUID studyId,@Valid @RequestBody Medication r,Authentication a){requireParticipantAccess(studyId,r.participantId(),a.getName(),"EDIT");if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND study_id=?",Integer.class,r.participantId(),studyId)!=1)throw bad("Participant not found");if(r.ongoing()&&r.endDate()!=null)throw bad("Ongoing medication cannot have end date");UUID actor=actor(a.getName());UUID id=jdbc.queryForObject("INSERT INTO concomitant_medications(study_id,participant_id,medication_name,reported_term,dose,route,frequency,start_date,end_date,ongoing,indication,reported_by) VALUES(?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.participantId(),r.name(),r.reportedTerm(),r.dose(),r.route(),r.frequency(),r.startDate(),r.endDate(),r.ongoing(),r.indication(),actor);audit(studyId,actor,"CONCOMITANT_MEDICATION_REPORTED","CONMED",id,Map.of("participantId",r.participantId()));return jdbc.queryForMap("SELECT * FROM concomitant_medications WHERE id=?",id);}
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) UUID participantId,Authentication a){if(participantId==null){access.requireAccess(studyId,a.getName(),"READ");}else{requireParticipantAccess(studyId,participantId,a.getName(),"READ");}return jdbc.queryForList("SELECT * FROM concomitant_medications WHERE study_id=? AND (?::uuid IS NULL OR participant_id=?) ORDER BY created_at DESC",studyId,participantId,participantId);}
 @PatchMapping("/{id}/status") @Transactional public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID id,@RequestBody Status r,Authentication a){requireMedicationAccess(studyId,id,a.getName(),"REVIEW");if(!Set.of("REVIEWED","QUERIED","CANCELLED").contains(r.status()))throw bad("Invalid status");jdbc.update("UPDATE concomitant_medications SET status=?,updated_at=now() WHERE id=? AND study_id=?",r.status(),id,studyId);audit(studyId,actor(a.getName()),"CONMED_STATUS_CHANGED","CONMED",id,Map.of("status",r.status()));return jdbc.queryForMap("SELECT * FROM concomitant_medications WHERE id=? AND study_id=?",id,studyId);}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
 private void requireMedicationAccess(UUID study,UUID id,String email,String level){UUID participant=jdbc.query("SELECT participant_id FROM concomitant_medications WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,id,study);if(participant==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Medication not found");requireParticipantAccess(study,participant,email,level);}
 public record Medication(@NotNull UUID participantId,@NotBlank String name,String reportedTerm,String dose,String route,String frequency,java.time.LocalDate startDate,java.time.LocalDate endDate,boolean ongoing,String indication){} public record Status(String status){}

}
