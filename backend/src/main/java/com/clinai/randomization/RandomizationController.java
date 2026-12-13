package com.clinai.randomization;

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
@RequestMapping("/api/v1/studies/{studyId}/randomization")
public class RandomizationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public RandomizationController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @PostMapping("/schemes") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createScheme(@PathVariable UUID studyId,@Valid @RequestBody SchemeRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"ADMIN");
  if(r.allocationRatio().isEmpty()||r.allocationRatio().values().stream().anyMatch(v->v==null||v<1))throw bad("Allocation ratios must be positive integers");
  UUID actor=actor(auth.getName());
  try{UUID id=jdbc.queryForObject("INSERT INTO randomization_schemes(study_id,scheme_code,name,allocation_ratio,stratification_factors,created_by) VALUES(?,?,?,?::jsonb,?::jsonb,?) RETURNING id",UUID.class,studyId,r.schemeCode().trim(),r.name().trim(),mapper.writeValueAsString(r.allocationRatio()),mapper.writeValueAsString(r.stratificationFactors()==null?List.of():r.stratificationFactors()),actor);audit(studyId,actor,"RANDOMIZATION_SCHEME_CREATED",id,Map.of("schemeCode",r.schemeCode()));return scheme(studyId,id);}catch(Exception e){if(e instanceof ResponseStatusException re)throw re;throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unable to create scheme",e);}
 }
 @PostMapping("/schemes/{schemeId}/allocations") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> addAllocations(@PathVariable UUID studyId,@PathVariable UUID schemeId,@Valid @RequestBody AllocationRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"ADMIN"); Map<String,Object> scheme=scheme(studyId,schemeId);
  if(!"DRAFT".equals(scheme.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Allocations can only be loaded into a draft scheme");
  UUID actor=actor(auth.getName()); int count=0;
  for(Allocation a:r.allocations()){
   if(a.sequenceNumber()<1||a.allocationCode().isBlank())throw bad("Invalid allocation row");
   jdbc.update("INSERT INTO randomization_slots(study_id,scheme_id,sequence_number,allocation_code,stratum_key) VALUES(?,?,?,?,?)",studyId,schemeId,a.sequenceNumber(),a.allocationCode().trim(),a.stratumKey()==null?"DEFAULT":a.stratumKey().trim());count++;
  }
  audit(studyId,actor,"RANDOMIZATION_ALLOCATIONS_LOADED",schemeId,Map.of("count",count));return Map.of("schemeId",schemeId,"inserted",count);
 }
 @PatchMapping("/schemes/{schemeId}/status") @Transactional
 public Map<String,Object> status(@PathVariable UUID studyId,@PathVariable UUID schemeId,@Valid @RequestBody StatusRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"ADMIN");Map<String,Object> old=scheme(studyId,schemeId);String current=String.valueOf(old.get("status")),next=r.status().toUpperCase(Locale.ROOT);
  Map<String,Set<String>> transitions=Map.of("DRAFT",Set.of("ACTIVE","CLOSED"),"ACTIVE",Set.of("PAUSED","CLOSED"),"PAUSED",Set.of("ACTIVE","CLOSED"),"CLOSED",Set.of());
  if(!transitions.getOrDefault(current,Set.of()).contains(next))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid scheme status transition");
  if(next.equals("ACTIVE")&&jdbc.queryForObject("SELECT count(*) FROM randomization_slots WHERE scheme_id=?",Integer.class,schemeId)==0)throw bad("Cannot activate a scheme without allocation slots");
  UUID actor=actor(auth.getName());jdbc.update("UPDATE randomization_schemes SET status=? WHERE id=? AND study_id=?",next,schemeId,studyId);audit(studyId,actor,"RANDOMIZATION_SCHEME_STATUS_CHANGED",schemeId,Map.of("from",current,"to",next));return scheme(studyId,schemeId);
 }
 @PostMapping("/schemes/{schemeId}/assign") @Transactional
 public Map<String,Object> assign(@PathVariable UUID studyId,@PathVariable UUID schemeId,@Valid @RequestBody AssignmentRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW");Map<String,Object> s=scheme(studyId,schemeId);
  if(!"ACTIVE".equals(s.get("status")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Scheme is not active");
  if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND study_id=?",Integer.class,r.participantId(),studyId)!=1)throw bad("Participant not found in study");
  String stratum=r.stratumKey()==null?"DEFAULT":r.stratumKey().trim();UUID actor=actor(auth.getName());
  Map<String,Object> slot;
  try{slot=jdbc.queryForMap("SELECT * FROM randomization_slots WHERE scheme_id=? AND study_id=? AND stratum_key=? AND assigned_participant_id IS NULL ORDER BY sequence_number LIMIT 1 FOR UPDATE",schemeId,studyId,stratum);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.CONFLICT,"No allocation available for this stratum");}
  UUID slotId=(UUID)slot.get("id");
  jdbc.update("UPDATE randomization_slots SET assigned_participant_id=?,assigned_at=now(),assigned_by=? WHERE id=? AND assigned_participant_id IS NULL",r.participantId(),actor,slotId);
  jdbc.update("INSERT INTO randomization_audit(study_id,scheme_id,slot_id,participant_id,action,actor_id) VALUES(?,?,?,?,?,?)",studyId,schemeId,slotId,r.participantId(),"ASSIGNED",actor);
  audit(studyId,actor,"PARTICIPANT_RANDOMIZED",r.participantId(),Map.of("schemeId",schemeId,"assignmentId",slotId));
  return Map.of("participantId",r.participantId(),"assignmentId",slotId,"sequenceNumber",slot.get("sequence_number"),"allocationCode",slot.get("allocation_code"),"stratumKey",stratum,"assignedAt",jdbc.queryForObject("SELECT assigned_at FROM randomization_slots WHERE id=?",java.time.OffsetDateTime.class,slotId));
 }
 @GetMapping("/schemes") public List<Map<String,Object>> schemes(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return jdbc.queryForList("SELECT id,study_id,scheme_code,name,status,created_at FROM randomization_schemes WHERE study_id=? ORDER BY created_at DESC",studyId);}
 @GetMapping("/schemes/{schemeId}/assignments") public List<Map<String,Object>> assignments(@PathVariable UUID studyId,@PathVariable UUID schemeId,Authentication auth){access.requireAccess(studyId,auth.getName(),"ADMIN");scheme(studyId,schemeId);return jdbc.queryForList("SELECT slot_id,participant_id,action,actor_id,occurred_at FROM randomization_audit WHERE study_id=? AND scheme_id=? ORDER BY occurred_at DESC",studyId,schemeId);}
 private Map<String,Object> scheme(UUID study,UUID id){try{return jdbc.queryForMap("SELECT * FROM randomization_schemes WHERE id=? AND study_id=?",id,study);}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Randomization scheme not found");}}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'RANDOMIZATION',?,?::jsonb)",study,actor,action,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record SchemeRequest(@NotBlank @Size(max=100) String schemeCode,@NotBlank @Size(max=200) String name,@NotEmpty Map<@NotBlank String,@NotNull @Min(1) Integer> allocationRatio,List<String> stratificationFactors){}
 public record Allocation(String allocationCode,@NotNull Long sequenceNumber,String stratumKey){}
 public record AllocationRequest(@NotEmpty @Size(max=10000) List<@Valid Allocation> allocations){}
 public record StatusRequest(@NotBlank String status){}
 public record AssignmentRequest(@NotNull UUID participantId,String stratumKey){}
}
