package com.clinai.safety;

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
@RequestMapping("/api/v1/studies/{studyId}/safety-events")
public class SafetyEventController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public SafetyEventController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> report(@PathVariable UUID studyId,@Valid @RequestBody EventRequest r,Authentication auth){
  access.requireSiteAccess(studyId,r.siteId(),auth.getName(),"EDIT");
  if(r.endDate()!=null&&r.endDate().isBefore(r.onsetDate()))throw bad("endDate cannot be before onsetDate");
  requireParticipant(studyId,r.siteId(),r.participantId());
  String severity=upper(r.severity()), expectedness=upper(r.expectedness()), causality=upper(r.investigatorCausality()), outcome=upper(r.outcome());
  Set<String> criteria=new HashSet<>(); if(r.seriousnessCriteria()!=null)r.seriousnessCriteria().forEach(x->criteria.add(upper(x)));
  if(r.serious()&&criteria.isEmpty())throw bad("At least one seriousness criterion is required for a serious event");
  if(!Set.of("MILD","MODERATE","SEVERE").contains(severity))throw bad("Invalid severity");
  if(!Set.of("EXPECTED","UNEXPECTED","UNKNOWN").contains(expectedness))throw bad("Invalid expectedness");
  if(!Set.of("RELATED","NOT_RELATED","POSSIBLY_RELATED","UNKNOWN").contains(causality))throw bad("Invalid investigator causality");
  if(!Set.of("RECOVERED","RECOVERING","NOT_RECOVERED","RECOVERED_WITH_SEQUELAE","FATAL","UNKNOWN").contains(outcome))throw bad("Invalid outcome");
  Set<String> allowed=Set.of("DEATH","LIFE_THREATENING","HOSPITALIZATION","DISABILITY","CONGENITAL_ANOMALY","OTHER_MEDICALLY_IMPORTANT");
  if(!allowed.containsAll(criteria))throw bad("Invalid seriousness criterion");
  UUID actor=actor(auth.getName());
  UUID id=jdbc.queryForObject("""
   INSERT INTO safety_events(study_id,site_id,participant_id,event_code,verbatim_term,description,onset_date,end_date,severity,serious,seriousness_criteria,expectedness,investigator_causality,outcome,reported_by)
   VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id
   """,UUID.class,studyId,r.siteId(),r.participantId(),r.eventCode().trim(),r.verbatimTerm().trim(),r.description().trim(),r.onsetDate(),r.endDate(),severity,r.serious(),("{"+String.join(",",criteria)+"}"),expectedness,causality,outcome,actor);
  audit(studyId,actor,"SAFETY_EVENT_REPORTED",id,Map.of("serious",r.serious(),"severity",severity,"eventCode",r.eventCode()));
  return detail(studyId,id);
 }
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) String status,@RequestParam(required=false) UUID siteId,@RequestParam(required=false) Boolean serious,Authentication auth){
  if(siteId==null){access.requireAccess(studyId,auth.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}
  if(status!=null&&!Set.of("REPORTED","UNDER_REVIEW","FOLLOW_UP_REQUIRED","REVIEWED","CLOSED").contains(status))throw bad("Invalid status");
  return jdbc.queryForList("SELECT e.*,s.site_code,p.participant_code FROM safety_events e JOIN trial_sites s ON s.id=e.site_id AND s.study_id=e.study_id JOIN participants p ON p.id=e.participant_id AND p.study_id=e.study_id WHERE e.study_id=? AND (?::text IS NULL OR e.status=?) AND (?::uuid IS NULL OR e.site_id=?) AND (?::boolean IS NULL OR e.serious=?) ORDER BY e.created_at DESC",studyId,status,status,siteId,siteId,serious,serious);
 }
 @GetMapping("/{eventId}") public Map<String,Object> get(@PathVariable UUID studyId,@PathVariable UUID eventId,Authentication auth){requireEventSiteAccess(studyId,eventId,auth.getName(),"READ");return detail(studyId,eventId);}
 @PostMapping("/{eventId}/follow-ups") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> followup(@PathVariable UUID studyId,@PathVariable UUID eventId,@Valid @RequestBody FollowupRequest r,Authentication auth){
  requireEventSiteAccess(studyId,eventId,auth.getName(),"EDIT"); Map<String,Object> e=detail(studyId,eventId);
  if("CLOSED".equals(e.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Event is closed");
  UUID actor=actor(auth.getName()); UUID id=jdbc.queryForObject("INSERT INTO safety_event_followups(study_id,event_id,followup_note,source_reference,recorded_by) VALUES(?,?,?,?,?) RETURNING id",UUID.class,studyId,eventId,r.note().trim(),r.sourceReference(),actor);
  jdbc.update("UPDATE safety_events SET status='FOLLOW_UP_REQUIRED',updated_at=now() WHERE id=? AND study_id=?",eventId,studyId);
  audit(studyId,actor,"SAFETY_EVENT_FOLLOWUP_RECORDED",eventId,Map.of("followupId",id));
  return jdbc.queryForMap("SELECT * FROM safety_event_followups WHERE id=? AND study_id=?",id,studyId);
 }
 @PostMapping("/{eventId}/review") @Transactional
 public Map<String,Object> review(@PathVariable UUID studyId,@PathVariable UUID eventId,@Valid @RequestBody ReviewRequest r,Authentication auth){
  requireEventSiteAccess(studyId,eventId,auth.getName(),"REVIEW"); Map<String,Object> e=detail(studyId,eventId);
  if("CLOSED".equals(e.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Event is closed");
  String decision=upper(r.decision()); if(!Set.of("REVIEWED","FOLLOW_UP_REQUIRED","CLOSED").contains(decision))throw bad("Invalid review decision");
  UUID actor=actor(auth.getName());
  jdbc.update("UPDATE safety_events SET status=?,reviewer_assessment=?,reviewed_by=?,reviewed_at=now(),updated_at=now() WHERE id=? AND study_id=?",decision,r.assessment().trim(),actor,eventId,studyId);
  audit(studyId,actor,"SAFETY_EVENT_REVIEWED",eventId,Map.of("decision",decision));
  return detail(studyId,eventId);
 }
 private void requireEventSiteAccess(UUID study,UUID eventId,String email,String level){UUID siteId=jdbc.query("SELECT site_id FROM safety_events WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,eventId,study);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Safety event not found");access.requireSiteAccess(study,siteId,email,level);}
 private Map<String,Object> detail(UUID study,UUID id){try{Map<String,Object> e=jdbc.queryForMap("SELECT * FROM safety_events WHERE id=? AND study_id=?",id,study);e.put("followUps",jdbc.queryForList("SELECT * FROM safety_event_followups WHERE event_id=? AND study_id=? ORDER BY recorded_at",id,study));return e;}catch(org.springframework.dao.EmptyResultDataAccessException ex){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Safety event not found");}}
 private void requireParticipant(UUID study,UUID site,UUID participant){if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND site_id=? AND study_id=?",Integer.class,participant,site,study)!=1)throw bad("Participant does not belong to site and study");}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String event,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'SAFETY_EVENT',?,?::jsonb)",study,actor,event,id,mapper.writeValueAsString(payload));}catch(Exception ex){throw new IllegalStateException("Audit write failed",ex);}}
 private String upper(String v){return v.toUpperCase(Locale.ROOT);}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record EventRequest(@NotNull UUID siteId,@NotNull UUID participantId,@NotBlank @Size(max=100) String eventCode,@NotBlank @Size(max=300) String verbatimTerm,@NotBlank @Size(max=4000) String description,@NotNull LocalDate onsetDate,LocalDate endDate,@NotBlank String severity,boolean serious,List<@NotBlank String> seriousnessCriteria,@NotBlank String expectedness,@NotBlank String investigatorCausality,@NotBlank String outcome){}
 public record FollowupRequest(@NotBlank @Size(max=4000) String note,@Size(max=1000) String sourceReference){}
 public record ReviewRequest(@NotBlank String decision,@NotBlank @Size(max=4000) String assessment){}
}
