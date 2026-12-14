package com.clinai.validation;
import com.clinai.security.StudyAccessService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/validation")
public class ValidationController {
 private final JdbcTemplate jdbc; private final StudyAccessService access;
 private final ValidationEngine engine; private final ObjectMapper mapper;
 public ValidationController(JdbcTemplate jdbc,StudyAccessService access,ValidationEngine engine,ObjectMapper mapper){
  this.jdbc=jdbc;this.access=access;this.engine=engine;this.mapper=mapper;
 }
 @PostMapping("/rules") @ResponseStatus(HttpStatus.CREATED)
 public Map<String,Object> createRule(@PathVariable UUID studyId,@Valid @RequestBody ValidationRuleRequest q,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT");
  if(!"RANGE".equals(q.ruleType()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Only RANGE rules are currently supported");
  if(q.minimum()!=null&&q.maximum()!=null&&q.minimum()>q.maximum())throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"minimum must not exceed maximum");
  if(!Set.of("LOW","MEDIUM","HIGH","CRITICAL").contains(q.severity()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid severity");
  try{
   String config=mapper.writeValueAsString(Map.of("ruleType",q.ruleType(),"observationCode",q.observationCode(),
     "minimum",q.minimum()==null?Double.NEGATIVE_INFINITY:q.minimum(),"maximum",q.maximum()==null?Double.POSITIVE_INFINITY:q.maximum()));
   return jdbc.queryForMap("""
    INSERT INTO validation_rules(study_id,rule_code,name,description,rule_config,severity,created_by)
    VALUES (?, ?, ?, ?, ?::jsonb, CAST(? AS query_severity), (SELECT id FROM app_users WHERE lower(email)=lower(?)))
    RETURNING id,study_id,rule_code,name,description,rule_config,severity,version,is_active,created_at
    """,studyId,q.ruleCode(),q.name(),q.description(),config,q.severity(),auth.getName());
  }catch(Exception e){if(e instanceof org.springframework.dao.DuplicateKeyException)throw new ResponseStatusException(HttpStatus.CONFLICT,"Rule code/version already exists");throw new IllegalStateException("Could not save validation rule",e);}
 }
 @GetMapping("/rules")
 public List<Map<String,Object>> listRules(@PathVariable UUID studyId,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"READ");
  return jdbc.queryForList("SELECT id,rule_code,name,description,rule_config,severity,version,is_active,created_at FROM validation_rules WHERE study_id=? ORDER BY created_at DESC",studyId);
 }
 @PostMapping("/evaluate/{observationId}")
 public List<EvaluationResult> evaluate(@PathVariable UUID studyId,@PathVariable UUID observationId,Authentication auth){
  Map<String,Object> obs;
  try{obs=jdbc.queryForMap("SELECT id,participant_id,visit_id,observation_code,value_numeric FROM clinical_observations WHERE id=? AND study_id=?",observationId,studyId);}
  catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Observation not found");}
  UUID participantId=(UUID)obs.get("participant_id");
  UUID siteId=jdbc.query("SELECT site_id FROM participants WHERE id=? AND study_id=?",rs->rs.next()?rs.getObject(1,UUID.class):null,participantId,studyId);
  if(siteId==null)throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Participant not found");
  access.requireSiteAccess(studyId,siteId,auth.getName(),"REVIEW");
  String code=(String)obs.get("observation_code"); Number raw=(Number)obs.get("value_numeric");
  Double value=raw==null?null:raw.doubleValue();
  List<Map<String,Object>> rules=jdbc.queryForList("SELECT id,rule_code,rule_config,severity FROM validation_rules WHERE study_id=? AND is_active=true",studyId);
  List<EvaluationResult> results=new ArrayList<>();
  for(Map<String,Object> rule:rules){
   try{
    Map<String,Object> config=mapper.readValue(rule.get("rule_config").toString(),new TypeReference<>(){});
    if(!code.equals(config.get("observationCode")))continue;
    ValidationEngine.Evaluation evaluation=engine.evaluate(config,value);
    String status=evaluation.passed()?"PASSED":"FLAGGED";
    String finding=mapper.writeValueAsString(Map.of("ruleCode",rule.get("rule_code"),"message",evaluation.message(),"observationCode",code,"value",value==null?"MISSING":value));
    UUID resultId=jdbc.queryForObject("""
      INSERT INTO validation_results(study_id,rule_id,participant_id,visit_id,submission_id,status,finding)
      VALUES (?,?,?,? ,NULL,?,?::jsonb) RETURNING id
      """,UUID.class,studyId,rule.get("id"),obs.get("participant_id"),obs.get("visit_id"),status,finding);
    results.add(new EvaluationResult(resultId,(String)rule.get("rule_code"),status,evaluation.message(),String.valueOf(rule.get("severity"))));
   }catch(Exception e){throw new IllegalStateException("Failed to evaluate rule "+rule.get("rule_code"),e);}
  }
  return results;
 }
 public record EvaluationResult(UUID resultId,String ruleCode,String status,String message,String severity){}
}
