package com.clinai.monitoring;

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
@RequestMapping("/api/v1/studies/{studyId}/monitoring")
public class MonitoringController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public MonitoringController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @PostMapping("/plans") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createPlan(@PathVariable UUID studyId,@Valid @RequestBody PlanRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT"); UUID actor=actor(auth.getName());
  UUID id=jdbc.queryForObject("INSERT INTO monitoring_plans(study_id,plan_code,name,monitoring_approach,version,created_by) VALUES(?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.planCode().trim(),r.name().trim(),r.approach().toUpperCase(Locale.ROOT),r.version(),actor);
  audit(studyId,actor,"MONITORING_PLAN_CREATED","MONITORING_PLAN",id,Map.of("planCode",r.planCode(),"approach",r.approach()));
  return jdbc.queryForMap("SELECT * FROM monitoring_plans WHERE id=? AND study_id=?",id,studyId);
 }
 @GetMapping("/plans") public List<Map<String,Object>> plans(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return jdbc.queryForList("SELECT * FROM monitoring_plans WHERE study_id=? ORDER BY plan_code,version DESC",studyId);}

 @PostMapping("/visits") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> schedule(@PathVariable UUID studyId,@Valid @RequestBody VisitRequest r,Authentication auth){
  access.requireSiteAccess(studyId,r.siteId(),auth.getName(),"EDIT"); UUID actor=actor(auth.getName());
  if(r.endDate().isBefore(r.startDate()))throw bad("endDate must be on or after startDate");
  requirePlan(studyId,r.planId()); requireSite(studyId,r.siteId());
  if(r.monitorId()!=null) requireActiveUser(r.monitorId());
  UUID id=jdbc.queryForObject("""
   INSERT INTO monitoring_visits(study_id,site_id,plan_id,visit_type,planned_start,planned_end,lead_monitor_id,created_by)
   VALUES(?,?,?,?,?,?,?,?) RETURNING id
   """,UUID.class,studyId,r.siteId(),r.planId(),r.visitType().toUpperCase(Locale.ROOT),r.startDate(),r.endDate(),r.monitorId(),actor);
  audit(studyId,actor,"MONITORING_VISIT_SCHEDULED","MONITORING_VISIT",id,Map.of("siteId",r.siteId(),"startDate",r.startDate(),"endDate",r.endDate()));
  return visit(studyId,id);
 }
 @GetMapping("/visits") public List<Map<String,Object>> visits(@PathVariable UUID studyId,
   @RequestParam(required=false) UUID siteId,@RequestParam(required=false) String status,Authentication auth){
  if(siteId==null){access.requireAccess(studyId,auth.getName(),"READ");}else{access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}
  if(status!=null&&!Set.of("PLANNED","CONFIRMED","IN_PROGRESS","COMPLETED","CANCELLED").contains(status))throw bad("Invalid visit status");
  return jdbc.queryForList("""
   SELECT v.*,s.site_code,s.name site_name,p.plan_code,p.name plan_name,u.email monitor_email
   FROM monitoring_visits v JOIN trial_sites s ON s.id=v.site_id AND s.study_id=v.study_id
   JOIN monitoring_plans p ON p.id=v.plan_id AND p.study_id=v.study_id
   LEFT JOIN app_users u ON u.id=v.lead_monitor_id
   WHERE v.study_id=? AND (?::uuid IS NULL OR v.site_id=?) AND (?::text IS NULL OR v.status=?)
   ORDER BY v.planned_start DESC
   """,studyId,siteId,siteId,status,status);
 }
 @GetMapping("/visits/{visitId}") public Map<String,Object> getVisit(@PathVariable UUID studyId,@PathVariable UUID visitId,Authentication auth){requireVisitSiteAccess(studyId,visitId,auth.getName(),"READ");return visit(studyId,visitId);}

 @PatchMapping("/visits/{visitId}/status") @Transactional
 public Map<String,Object> changeVisit(@PathVariable UUID studyId,@PathVariable UUID visitId,@Valid @RequestBody VisitStatusRequest r,Authentication auth){
  requireVisitSiteAccess(studyId,visitId,auth.getName(),"REVIEW"); Map<String,Object> old=visit(studyId,visitId);
  String next=r.status().toUpperCase(Locale.ROOT), current=String.valueOf(old.get("status"));
  Map<String,Set<String>> transitions=Map.of("PLANNED",Set.of("CONFIRMED","CANCELLED"),"CONFIRMED",Set.of("IN_PROGRESS","CANCELLED"),"IN_PROGRESS",Set.of("COMPLETED","CANCELLED"),"COMPLETED",Set.of(),"CANCELLED",Set.of());
  if(!transitions.getOrDefault(current,Set.of()).contains(next))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid monitoring visit status transition");
  LocalDate actualStart=r.actualStart(),actualEnd=r.actualEnd();
  if(next.equals("IN_PROGRESS")&&actualStart==null)actualStart=LocalDate.now();
  if(next.equals("COMPLETED")&&actualEnd==null)actualEnd=LocalDate.now();
  if(actualStart!=null&&actualEnd!=null&&actualEnd.isBefore(actualStart))throw bad("actualEnd must be on or after actualStart");
  jdbc.update("UPDATE monitoring_visits SET status=?,actual_start=COALESCE(?,actual_start),actual_end=COALESCE(?,actual_end),visit_summary=COALESCE(?,visit_summary),updated_at=now() WHERE id=? AND study_id=?",next,actualStart,actualEnd,r.summary(),visitId,studyId);
  audit(studyId,actor(auth.getName()),"MONITORING_VISIT_STATUS_CHANGED","MONITORING_VISIT",visitId,Map.of("from",current,"to",next));
  return visit(studyId,visitId);
 }

 @PostMapping("/visits/{visitId}/findings") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> finding(@PathVariable UUID studyId,@PathVariable UUID visitId,@Valid @RequestBody FindingRequest r,Authentication auth){
  requireVisitSiteAccess(studyId,visitId,auth.getName(),"REVIEW"); Map<String,Object> v=visit(studyId,visitId);
  if(!Set.of("IN_PROGRESS","COMPLETED").contains(v.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Findings can only be recorded for an in-progress or completed visit");
  UUID actor=actor(auth.getName());
  UUID id=jdbc.queryForObject("""
   INSERT INTO monitoring_findings(study_id,visit_id,category,severity,description,evidence_reference,identified_by)
   VALUES(?,?,?,?,?,?,?) RETURNING id
   """,UUID.class,studyId,visitId,r.category().toUpperCase(Locale.ROOT),r.severity().toUpperCase(Locale.ROOT),r.description().trim(),r.evidenceReference(),actor);
  audit(studyId,actor,"MONITORING_FINDING_CREATED","MONITORING_FINDING",id,Map.of("visitId",visitId,"category",r.category(),"severity",r.severity()));
  return jdbc.queryForMap("SELECT * FROM monitoring_findings WHERE id=? AND study_id=?",id,studyId);
 }
 @GetMapping("/visits/{visitId}/findings") public List<Map<String,Object>> findings(@PathVariable UUID studyId,@PathVariable UUID visitId,Authentication auth){
  requireVisitSiteAccess(studyId,visitId,auth.getName(),"READ"); visit(studyId,visitId);
  return jdbc.queryForList("SELECT * FROM monitoring_findings WHERE study_id=? AND visit_id=? ORDER BY identified_at DESC",studyId,visitId);
 }
 @PostMapping("/findings/{findingId}/actions") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createAction(@PathVariable UUID studyId,@PathVariable UUID findingId,@Valid @RequestBody ActionRequest r,Authentication auth){
  requireFindingSiteAccess(studyId,findingId,auth.getName(),"REVIEW"); requireFinding(studyId,findingId); UUID actor=actor(auth.getName());
  if(r.assignedTo()!=null)requireActiveUser(r.assignedTo());
  UUID id=jdbc.queryForObject("INSERT INTO monitoring_actions(study_id,finding_id,description,assigned_to,due_date,created_by) VALUES(?,?,?,?,?,?) RETURNING id",UUID.class,studyId,findingId,r.description().trim(),r.assignedTo(),r.dueDate(),actor);
  audit(studyId,actor,"MONITORING_ACTION_CREATED","MONITORING_ACTION",id,Map.of("findingId",findingId,"dueDate",r.dueDate()==null?"":r.dueDate()));
  return action(studyId,id);
 }
 @PatchMapping("/actions/{actionId}") @Transactional
 public Map<String,Object> updateAction(@PathVariable UUID studyId,@PathVariable UUID actionId,@Valid @RequestBody ActionUpdateRequest r,Authentication auth){
  requireActionSiteAccess(studyId,actionId,auth.getName(),"REVIEW"); Map<String,Object> old=action(studyId,actionId);
  String next=r.status().toUpperCase(Locale.ROOT), current=String.valueOf(old.get("status"));
  Map<String,Set<String>> allowed=Map.of("OPEN",Set.of("IN_PROGRESS","CANCELLED"),"IN_PROGRESS",Set.of("COMPLETED","CANCELLED"),"COMPLETED",Set.of("VERIFIED"),"VERIFIED",Set.of(),"CANCELLED",Set.of());
  if(!allowed.getOrDefault(current,Set.of()).contains(next))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid action status transition");
  UUID actor=actor(auth.getName()); if(next.equals("VERIFIED")){jdbc.update("UPDATE monitoring_actions SET status=?,completion_note=COALESCE(?,completion_note),verified_by=?,verified_at=now(),updated_at=now() WHERE id=? AND study_id=?",next,r.note(),actor,actionId,studyId);}
  else {jdbc.update("UPDATE monitoring_actions SET status=?,completion_note=COALESCE(?,completion_note),completed_at=CASE WHEN ?='COMPLETED' THEN now() ELSE completed_at END,updated_at=now() WHERE id=? AND study_id=?",next,r.note(),next,actionId,studyId);}
  audit(studyId,actor,"MONITORING_ACTION_STATUS_CHANGED","MONITORING_ACTION",actionId,Map.of("from",current,"to",next));
  return action(studyId,actionId);
 }

 private void requireVisitSiteAccess(UUID study,UUID visitId,String email,String level){UUID siteId=jdbc.query("SELECT site_id FROM monitoring_visits WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,visitId,study);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Monitoring visit not found");access.requireSiteAccess(study,siteId,email,level);}
 private void requireFindingSiteAccess(UUID study,UUID findingId,String email,String level){UUID siteId=jdbc.query("SELECT v.site_id FROM monitoring_findings f JOIN monitoring_visits v ON v.id=f.visit_id AND v.study_id=f.study_id WHERE f.id=? AND f.study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,findingId,study);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Monitoring finding not found");access.requireSiteAccess(study,siteId,email,level);}
 private void requireActionSiteAccess(UUID study,UUID actionId,String email,String level){UUID siteId=jdbc.query("SELECT v.site_id FROM monitoring_actions a JOIN monitoring_findings f ON f.id=a.finding_id AND f.study_id=a.study_id JOIN monitoring_visits v ON v.id=f.visit_id AND v.study_id=f.study_id WHERE a.id=? AND a.study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,actionId,study);if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Monitoring action not found");access.requireSiteAccess(study,siteId,email,level);}
 private Map<String,Object> visit(UUID study,UUID id){
  try{Map<String,Object> v=jdbc.queryForMap("""
   SELECT v.*,s.site_code,s.name site_name,p.plan_code,p.name plan_name,u.email monitor_email
   FROM monitoring_visits v JOIN trial_sites s ON s.id=v.site_id AND s.study_id=v.study_id
   JOIN monitoring_plans p ON p.id=v.plan_id AND p.study_id=v.study_id LEFT JOIN app_users u ON u.id=v.lead_monitor_id
   WHERE v.id=? AND v.study_id=?
   """,id,study);
   v.put("findings",jdbc.queryForList("SELECT * FROM monitoring_findings WHERE visit_id=? AND study_id=? ORDER BY identified_at DESC",id,study)); return v;
  }catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Monitoring visit not found");}
 }
 private Map<String,Object> action(UUID study,UUID id){try{return jdbc.queryForMap("SELECT * FROM monitoring_actions WHERE id=? AND study_id=?",id,study);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Monitoring action not found");}}
 private void requirePlan(UUID study,UUID id){if(jdbc.queryForObject("SELECT count(*) FROM monitoring_plans WHERE id=? AND study_id=? AND is_active=true",Integer.class,id,study)!=1)throw bad("Active monitoring plan not found in study");}
 private void requireSite(UUID study,UUID id){if(jdbc.queryForObject("SELECT count(*) FROM trial_sites WHERE id=? AND study_id=?",Integer.class,id,study)!=1)throw bad("Site not found in study");}
 private void requireFinding(UUID study,UUID id){if(jdbc.queryForObject("SELECT count(*) FROM monitoring_findings WHERE id=? AND study_id=?",Integer.class,id,study)!=1)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Finding not found");}
 private void requireActiveUser(UUID id){if(jdbc.queryForObject("SELECT count(*) FROM app_users WHERE id=? AND is_active=true",Integer.class,id)!=1)throw bad("Active user not found");}
 private UUID actor(String email){try{return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}catch(Exception e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Active user not found");}}
 private void audit(UUID study,UUID actor,String event,String type,UUID id,Object data){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,?,?,?::jsonb)",study,actor,event,type,id,mapper.writeValueAsString(data));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record PlanRequest(@NotBlank @Size(max=100) String planCode,@NotBlank @Size(max=200) String name,@NotBlank String approach,@NotNull @Min(1) Integer version){}
 public record VisitRequest(@NotNull UUID siteId,@NotNull UUID planId,@NotBlank String visitType,@NotNull LocalDate startDate,@NotNull LocalDate endDate,UUID monitorId){}
 public record VisitStatusRequest(@NotBlank String status,LocalDate actualStart,LocalDate actualEnd,@Size(max=4000) String summary){}
 public record FindingRequest(@NotBlank String category,@NotBlank String severity,@NotBlank @Size(max=4000) String description,@Size(max=1000) String evidenceReference){}
 public record ActionRequest(@NotBlank @Size(max=4000) String description,UUID assignedTo,LocalDate dueDate){}
 public record ActionUpdateRequest(@NotBlank String status,@Size(max=4000) String note){}
}