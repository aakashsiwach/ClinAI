package com.clinai.specimen;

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
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/specimens")
public class SpecimenController {
 private final JdbcTemplate jdbc;private final StudyAccessService access;private final ObjectMapper mapper;
 public SpecimenController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}
 @PostMapping("/types") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> createType(@PathVariable UUID studyId,@Valid @RequestBody TypeRequest r,Authentication auth){access.requireAccess(studyId,auth.getName(),"EDIT");UUID actor=actor(auth.getName());UUID id=jdbc.queryForObject("INSERT INTO specimen_types(study_id,type_code,name,container_type) VALUES(?,?,?,?) RETURNING id",UUID.class,studyId,r.typeCode().trim(),r.name().trim(),r.containerType());audit(studyId,actor,"SPECIMEN_TYPE_CREATED",id,Map.of("typeCode",r.typeCode()));return jdbc.queryForMap("SELECT * FROM specimen_types WHERE id=? AND study_id=?",id,studyId);}
 @GetMapping("/types") public List<Map<String,Object>> types(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return jdbc.queryForList("SELECT * FROM specimen_types WHERE study_id=? ORDER BY type_code",studyId);}
 @PostMapping @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> collect(@PathVariable UUID studyId,@Valid @RequestBody CollectionRequest r,Authentication auth){
  access.requireSiteAccess(studyId,r.siteId(),auth.getName(),"EDIT");requireParticipant(studyId,r.siteId(),r.participantId());requireType(studyId,r.specimenTypeId());
  if(r.visitId()!=null&&jdbc.queryForObject("SELECT count(*) FROM participant_visits WHERE id=? AND participant_id=? AND study_id=?",Integer.class,r.visitId(),r.participantId(),studyId)!=1)throw bad("Visit does not belong to participant");
  UUID actor=actor(auth.getName());UUID id=jdbc.queryForObject("INSERT INTO specimens(study_id,specimen_code,participant_id,site_id,visit_id,specimen_type_id,collected_at,collected_by,volume,volume_unit,notes) VALUES(?,?,?,?,?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,r.specimenCode().trim(),r.participantId(),r.siteId(),r.visitId(),r.specimenTypeId(),r.collectedAt(),actor,r.volume(),r.volumeUnit(),r.notes());
  event(studyId,id,"COLLECTED",r.collectedAt(),r.location(),r.temperatureC(),r.notes(),r.referenceCode(),actor);
  audit(studyId,actor,"SPECIMEN_COLLECTED",id,Map.of("specimenCode",r.specimenCode()));return detail(studyId,id);
 }
 @GetMapping public List<Map<String,Object>> list(@PathVariable UUID studyId,@RequestParam(required=false) String status,@RequestParam(required=false) UUID participantId,@RequestParam(required=false) UUID siteId,Authentication auth){if(participantId!=null){requireParticipantAccess(studyId,participantId,auth.getName(),"READ");}else if(siteId!=null){access.requireSiteAccess(studyId,siteId,auth.getName(),"READ");}else{access.requireAccess(studyId,auth.getName(),"READ");}return jdbc.queryForList("SELECT s.*,t.type_code,t.name type_name,p.participant_code FROM specimens s JOIN specimen_types t ON t.id=s.specimen_type_id AND t.study_id=s.study_id JOIN participants p ON p.id=s.participant_id AND p.study_id=s.study_id WHERE s.study_id=? AND (?::text IS NULL OR s.status=?) AND (?::uuid IS NULL OR s.participant_id=?) AND (?::uuid IS NULL OR s.site_id=?) ORDER BY s.collected_at DESC",studyId,status,status,participantId,participantId,siteId,siteId);}
 @GetMapping("/{specimenId}") public Map<String,Object> get(@PathVariable UUID studyId,@PathVariable UUID specimenId,Authentication auth){requireSpecimenAccess(studyId,specimenId,auth.getName(),"READ");return detail(studyId,specimenId);}
 @PostMapping("/{specimenId}/events") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> addEvent(@PathVariable UUID studyId,@PathVariable UUID specimenId,@Valid @RequestBody EventRequest r,Authentication auth){
  requireSpecimenAccess(studyId,specimenId,auth.getName(),"EDIT");Map<String,Object> specimen=jdbc.queryForMap("SELECT status FROM specimens WHERE id=? AND study_id=? FOR UPDATE",specimenId,studyId);String type=r.eventType().toUpperCase(Locale.ROOT);
  Set<String> allowed=Set.of("PROCESSED","ALIQUOTED","STORED","SHIPPED","RECEIVED","TESTED","DISPOSED","REJECTED","LOCATION_CHANGED");if(!allowed.contains(type))throw bad("Invalid specimen event type");
  String status=switch(type){case "PROCESSED","ALIQUOTED"->"PROCESSING";case "STORED","LOCATION_CHANGED"->"STORED";case "SHIPPED"->"SHIPPED";case "RECEIVED"->"RECEIVED";case "TESTED"->"TESTED";case "DISPOSED"->"DISPOSED";case "REJECTED"->"REJECTED";default->throw bad("Unsupported event");};
  String current=String.valueOf(specimen.get("status"));if(Set.of("DISPOSED","REJECTED").contains(current))throw new ResponseStatusException(HttpStatus.CONFLICT,"Terminal specimen cannot receive further events");
  Set<String> transitions=switch(current){
   case "COLLECTED"->Set.of("PROCESSED","ALIQUOTED","STORED","REJECTED");
   case "PROCESSING"->Set.of("PROCESSED","ALIQUOTED","STORED","REJECTED");
   case "STORED"->Set.of("SHIPPED","TESTED","DISPOSED","REJECTED","LOCATION_CHANGED");
   case "SHIPPED"->Set.of("RECEIVED","REJECTED");
   case "RECEIVED"->Set.of("STORED","TESTED","DISPOSED","REJECTED","LOCATION_CHANGED");
   case "TESTED"->Set.of("STORED","DISPOSED","REJECTED","LOCATION_CHANGED");
   default->Set.of();
  };
  if(!transitions.contains(type))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid specimen transition: "+current+" -> "+type);
  UUID actor=actor(auth.getName());event(studyId,specimenId,type,r.eventAt(),r.location(),r.temperatureC(),r.details(),r.referenceCode(),actor);
  jdbc.update("UPDATE specimens SET status=? WHERE id=? AND study_id=?",status,specimenId,studyId);audit(studyId,actor,"SPECIMEN_STATUS_CHANGED",specimenId,Map.of("from",current,"to",status,"event",type));return detail(studyId,specimenId);
 }
 private void event(UUID study,UUID specimen,String type,OffsetDateTime at,String location,BigDecimal temp,String details,String reference,UUID actor){jdbc.update("INSERT INTO specimen_events(study_id,specimen_id,event_type,event_at,location,temperature_c,details,reference_code,recorded_by) VALUES(?,?,?,?,?,?,?,?,?)",study,specimen,type,at,location,temp,details,reference,actor);}
 private Map<String,Object> detail(UUID study,UUID id){try{Map<String,Object> s=jdbc.queryForMap("SELECT s.*,t.type_code,t.name type_name FROM specimens s JOIN specimen_types t ON t.id=s.specimen_type_id AND t.study_id=s.study_id WHERE s.id=? AND s.study_id=?",id,study);s.put("events",jdbc.queryForList("SELECT * FROM specimen_events WHERE specimen_id=? AND study_id=? ORDER BY event_at",id,study));return s;}catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Specimen not found");}}
 private void requireParticipantAccess(UUID study,UUID participant,String email,String level){UUID site=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participant,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");access.requireSiteAccess(study,site,email,level);}
 private void requireSpecimenAccess(UUID study,UUID specimen,String email,String level){UUID site=jdbc.query("SELECT site_id FROM specimens WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,specimen,study);if(site==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Specimen not found");access.requireSiteAccess(study,site,email,level);}
 private void requireParticipant(UUID study,UUID site,UUID participant){if(jdbc.queryForObject("SELECT count(*) FROM participants WHERE id=? AND site_id=? AND study_id=?",Integer.class,participant,site,study)!=1)throw bad("Participant does not belong to site and study");}
 private void requireType(UUID study,UUID type){if(jdbc.queryForObject("SELECT count(*) FROM specimen_types WHERE id=? AND study_id=?",Integer.class,type,study)!=1)throw bad("Specimen type not found");}
 private UUID actor(String email){return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}
 private void audit(UUID study,UUID actor,String action,UUID id,Object payload){try{jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'SPECIMEN',?,?::jsonb)",study,actor,action,id,mapper.writeValueAsString(payload));}catch(Exception e){throw new IllegalStateException("Audit write failed",e);}}
 private ResponseStatusException bad(String m){return new ResponseStatusException(HttpStatus.BAD_REQUEST,m);}
 public record TypeRequest(@NotBlank @Size(max=100) String typeCode,@NotBlank @Size(max=200) String name,@Size(max=100) String containerType){}
 public record CollectionRequest(@NotBlank @Size(max=100) String specimenCode,@NotNull UUID siteId,@NotNull UUID participantId,UUID visitId,@NotNull UUID specimenTypeId,@NotNull OffsetDateTime collectedAt,@DecimalMin("0.001") BigDecimal volume,@Size(max=20) String volumeUnit,@Size(max=1000) String notes,@Size(max=200) String location,BigDecimal temperatureC,@Size(max=100) String referenceCode){}
 public record EventRequest(@NotBlank String eventType,@NotNull OffsetDateTime eventAt,@Size(max=200) String location,BigDecimal temperatureC,@Size(max=2000) String details,@Size(max=100) String referenceCode){}
}
