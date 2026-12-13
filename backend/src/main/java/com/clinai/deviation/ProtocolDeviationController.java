package com.clinai.deviation;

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
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/deviations")
public class ProtocolDeviationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public ProtocolDeviationController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> report(@PathVariable UUID studyId,@Valid @RequestBody DeviationRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT"); UUID actor=actor(auth.getName());
  if(r.discoveredDate().isBefore(r.occurrenceDate()))throw bad("discoveredDate cannot be before occurrenceDate");
  requireSite(studyId,r.siteId()); if(r.participantId()!=null)requireParticipant(studyId,r.siteId(),r.participantId());
  if(r.visitId()!=null)requireVisit(studyId,r.participantId(),r.visitId());
  UUID id=jdbc.queryForObject("""
   INSERT INTO protocol_deviations(study_id,site_id,participant_id,visit_id,deviation_code,category,
    description,occurrence_date,discovered_date,severity,reported_by)
   VALUES(?,?,?,?,?,?,?,?,?,?::text,?) RETURNING id
   """,UUID.class,studyId,r.siteId(),r.participantId(),r.visitId(),r.deviationCode().trim(),
    r.category().toUpperCase(Locale.ROOT),r.description().trim(),r.occurrenceDate(),r.discoveredDate(),
    r.severity().toUpperCase(Locale.ROOT),actor);
  audit(studyId,actor,"PROTOCOL_DEVIATION_REPORTED",id,Map.of("code",r.deviationCode(),"category",r.category(),"severity",r.severity()));
  return detail(studyId,id);
 }
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,
  @RequestParam(required=false) String status,@RequestParam(required=false) UUID siteId,
  @RequestParam(required=false) String severity,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"READ");
  if(status!=null&&!Set.of("REPORTED","UNDER_REVIEW","ACTION_REQUIRED","CLOSED").contains(status))throw bad("Invalid status");
  if(severity!=null&&!Set.of("LOW","MEDIUM","HIGH","CRITICAL").contains(severity))throw bad("Invalid severity");
  return jdbc.queryForList("""
   SELECT d.*,s.site_code,p.participant_code FROM protocol_deviations d
   JOIN trial_sites s ON s.id=d.site_id AND s.study_id=d.study_id
   LEFT JOIN participants p ON p.id=d.participant_id AND p.study_id=d.study_id
   WHERE d.study_id=? AND (?::text IS NULL OR d.status=?) AND (?::uuid IS NULL OR d.site_id=?)
    AND (?::text IS NULL OR d.severity=?)
   ORDER BY d.created_at DESC
   """,studyId,status,status,siteId,siteId,severity,severity);
 }
 @GetMapping("/{id}") public Map<String,Object> get(@PathVariable UUID studyId,@PathVariable UUID id,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return detail(studyId,id);}
 @PostMapping("/{id}/review") @Transactional
 public Map<String,Object> review(@PathVariable UUID studyId,@PathVariable UUID id,@Valid @RequestBody ReviewRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW"); Map<String,Object> d=detail(studyId,id);
  if("CLOSED".equals(d.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Deviation is already closed");
  String decision=r.decision().toUpperCase(Locale.ROOT); if(!Set.of("ACCEPT","ACTION_REQUIRED","CLOSE").contains(decision))throw bad("Invalid review decision");
  if(decision.equals("CLOSE")){
   Integer pending=jdbc.queryForObject("SELECT count(*) FROM deviation_actions WHERE deviation_id=? AND study_id=? AND status NOT IN ('VERIFIED','CANCELLED')",Integer.class,id,studyId);
   if(pending!=null&&pending>0)throw new ResponseStatusException(HttpStatus.CONFLICT,"All corrective/preventive actions must be verified or cancelled before closure");
  }
  UUID actor=actor(auth.getName()); String status=decision.equals("CLOSE")?"CLOSED":decision.equals("ACTION_REQUIRED")?"ACTION_REQUIRED":"UNDER_REVIEW";
  jdbc.update("UPDATE protocol_deviations SET status=?,impact_assessment=COALESCE(?,impact_assessment),reviewed_by=?,reviewed_at=now(),closure_reason=CASE WHEN ?='CLOSED' THEN ? ELSE closure_reason END,closed_at=CASE WHEN ?='CLOSED' THEN now() ELSE closed_at END,updated_at=now() WHERE id=? AND study_id=?",status,r.impactAssessment(),actor,status,r.rationale(),status,id,studyId);
  jdbc.update("INSERT INTO deviation_reviews(study_id,deviation_id,reviewer_id,decision,rationale) VALUES(?,?,?,?,?)",studyId,id,actor,decision,r.rationale().trim());
  audit(studyId,actor,"PROTOCOL_DEVIATION_REVIEWED",id,Map.of("decision",decision,"status",status,"rationale",r.rationale()));
  return detail(studyId,id);
 }
 @PostMapping("/{id}/actions") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> addAction(@PathVariable UUID studyId,@PathVariable UUID id,@Valid @RequestBody ActionRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW"); Map<String,Object> d=detail(studyId,id);
  if("CLOSED".equals(d.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Cannot add action to closed deviation");
  UUID actor=actor(auth.getName()); if(r.assignedTo()!=null)activeUser(r.assignedTo());
  UUID action=jdbc.queryForObject("INSERT INTO deviation_actions(study_id,deviation_id,action_type,description,assigned_to,due_date,created_by) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,id,r.actionType().toUpperCase(Locale.ROOT),r.description().trim(),r.assignedTo(),r.dueDate(),actor);
  jdbc.update("UPDATE protocol_deviations SET status='ACTION_REQUIRED',updated_at=now() WHERE id=? AND study_id=?",id,studyId);
  audit(studyId,actor,"DEVIATION_ACTION_CREATED",action,Map.of("deviationId",id,"actionType",r.actionType()));
  return action(studyId,action);
 }
 @PatchMapping("/actions/{actionId}") @Transactional
 public Map<String,Object> updateAction(@PathVariable UUID studyId,@PathVariable UUID actionId,@Valid @RequestBody ActionUpdate r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW"); Map<String,Object> old=action(studyId,actionId);
  String current=old.get("status").toString(), next=r.status().toUpperCase(Locale.ROOT);
  Map<String,Set<String>> transitions=Map.of("OPEN",Set.of("IN_PROGRESS","CANCELLED"),"IN_PROGRESS",Set.of("COMPLETED","CANCELLED"),"COMPLETED",Set.of("VERIFIED"),"VERIFIED",Set.of(),"CANCELLED",Set.of());
  if(!transitions.getOrDefault(current,Set.of()).contains(next))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid action status transition");
  UUID actor=actor(auth.getName());
  if(next.equals("VERIFIED"))jdbc.update("UPDATE deviation_actions SET status=?,completion_note=COALESCE(?,completion_note),verified_by=?,verified_at=now(),updated_at=now() WHERE id=? AND study_id=?",next,r.note(),actor,actionId,studyId);
  else jdbc.update("UPDATE deviation_actions SET status=?,completion_note=COALESCE(?,completion_note),completed_at=CASE WHEN ?='COMPLETED' THEN now() ELSE completed_at END,updated_at=now() WHERE id=? AND study_id=?",next,r.note(),next,actionId,studyId);
  audit(studyId,actor,"DEVIATION_ACTION_STATUS_CHANGED",actionId,Map.of("from",current,"to",next)); return action(studyId,actionId);
 }
 private Map<String,Object> detail(UUID study,UUID id){
  try{Map<String,Object> d=jdbc.queryForMap("SELECT * FROM protocol_deviations WHERE id=? AND study_id=?",id,study);
   d.put("actions",jdbc.queryForList("SELECT * FROM deviation_actions WHERE deviation_id=? AND study_id=? ORDER BY created_at",id,study));
   d.put("reviews",jdbc.queryForList("SELECT * FROM deviation_reviews WHERE deviation_id=? AND study_id=? ORDER BY reviewed_at DESC",id,study));return d;
  }catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Protocol deviation not found");}
 }
 private Map<String,Object> action(UUID study,UUID id){try{return jdbc.queryForMap("SELECT * FROM deviation_actions WHERE id=? AND study_id=?",id,study);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Deviation action not found");}}
 private void requireSite(UUID study,UUID site){if(jdbc.queryForObject("SELECT count(*) FROM trial_sites WHERE id=? AND study_id=?",Integer.class,site,study)!=1)throw bad("Site not found in study");}
 private void requireParticipant(UUID study,UUID site,UUID participant){if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND site_id=? AND study_id=?",Integer.class,participant,site,study)!=1)throw bad("Participant does not belong to site and study");}
 private void requireVisit(UUID study,UUID participant,UUID visit){if(participant==null||jdbc.queryForObject("SELECT count(*) FROM participant_visits WHERE id=? AND participant_id=? AND study_id=?",Integer.class,visit,participant,study)!=1)throw bad("Visit does not belong to participant and study");}
 private void activeUser(UUID id){if(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE id=? AND is_active=true",Integer.class,id)!=1)throw bad("Assigned user is not active");}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String event,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'PROTOCOL_DEVIATION',?,?::jsonb)",study,actor,event,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record DeviationRequest(@NotBlank @Size(max=100) String deviationCode,@NotNull UUID siteId,UUID participantId,UUID visitId,@NotBlank String category,@NotBlank @Size(max=4000) String description,@NotNull LocalDate occurrenceDate,@NotNull LocalDate discoveredDate,@NotBlank String severity){}
 public record ReviewRequest(@NotBlank String decision,@NotBlank @Size(max=4000) String rationale,@Size(max=4000) String impactAssessment){}
 public record ActionRequest(@NotBlank String actionType,@NotBlank @Size(max=4000) String description,UUID assignedTo,LocalDate dueDate){}
 public record ActionUpdate(@NotBlank String status,@Size(max=4000) String note){}
}