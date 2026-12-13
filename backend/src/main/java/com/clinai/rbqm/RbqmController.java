package com.clinai.rbqm;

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
import java.math.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/studies/{studyId}/rbqm")
public class RbqmController {
 private static final String[] CODES={"AGED_UNRESOLVED_QUERIES","HIGH_CRITICAL_UNRESOLVED","FLAGGED_VALIDATION_RATE"};
 private final JdbcTemplate jdbc; private final StudyAccessService access; private final ObjectMapper mapper;
 public RbqmController(JdbcTemplate jdbc,StudyAccessService access,ObjectMapper mapper){this.jdbc=jdbc;this.access=access;this.mapper=mapper;}

 @GetMapping("/thresholds") public List<Map<String,Object>> thresholds(@PathVariable UUID studyId,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"READ"); defaults(studyId); return thresholdRows(studyId);
 }
 @PutMapping("/thresholds") @Transactional public List<Map<String,Object>> configure(@PathVariable UUID studyId,@Valid @RequestBody ThresholdRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"EDIT"); UUID actor=actor(auth.getName());
  BigDecimal[] w={r.agedWarning(),r.severeWarning(),r.flaggedWarning()}, c={r.agedCritical(),r.severeCritical(),r.flaggedCritical()};
  for(int i=0;i<3;i++){
   if(c[i].compareTo(w[i])<0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Critical thresholds must be >= warning thresholds");
   if(i==2&&c[i].compareTo(BigDecimal.valueOf(100))>0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Rate threshold cannot exceed 100");
   jdbc.update("INSERT INTO rbqm_thresholds(study_id,indicator_code,warning_threshold,critical_threshold,updated_by) VALUES(?,?,?,?,?) ON CONFLICT(study_id,indicator_code) DO UPDATE SET warning_threshold=EXCLUDED.warning_threshold,critical_threshold=EXCLUDED.critical_threshold,updated_by=EXCLUDED.updated_by,updated_at=now()",studyId,CODES[i],w[i],c[i],actor);
  }
  audit(studyId,actor,"RBQM_THRESHOLDS_UPDATED",null,Map.of("warning",List.of(w),"critical",List.of(c)));
  return thresholdRows(studyId);
 }
 @PostMapping("/assessments") @ResponseStatus(HttpStatus.CREATED) @Transactional
 public Map<String,Object> assess(@PathVariable UUID studyId,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW"); defaults(studyId); UUID actor=actor(auth.getName());
  Map<String,Map<String,Object>> limits=new HashMap<>(); for(var t:thresholdRows(studyId)) limits.put(t.get("indicator_code").toString(),t);
  List<Map<String,Object>> sites=jdbc.queryForList("SELECT id,site_code,name FROM trial_sites WHERE study_id=? ORDER BY site_code",studyId);
  List<Map<String,Object>> findings=new ArrayList<>(); int green=0,amber=0,red=0;
  for(var site:sites){
   UUID sid=(UUID)site.get("id");
   Map<String,Object> aged=jdbc.queryForMap("SELECT count(*) n FROM data_queries q JOIN participants p ON p.id=q.participant_id AND p.study_id=q.study_id WHERE q.study_id=? AND p.site_id=? AND q.status IN ('OPEN','ANSWERED') AND q.created_at<now()-interval '14 days'",studyId,sid);
   Map<String,Object> severe=jdbc.queryForMap("SELECT count(*) n FROM data_queries q JOIN participants p ON p.id=q.participant_id AND p.study_id=q.study_id WHERE q.study_id=? AND p.site_id=? AND q.status IN ('OPEN','ANSWERED') AND q.severity IN ('HIGH','CRITICAL')",studyId,sid);
   Map<String,Object> checks=jdbc.queryForMap("SELECT count(*) total,count(*) FILTER(WHERE v.status='FLAGGED') flagged FROM validation_results v JOIN participants p ON p.id=v.participant_id AND p.study_id=v.study_id WHERE v.study_id=? AND p.site_id=?",studyId,sid);
   BigDecimal total=dec(checks.get("total")), flagged=dec(checks.get("flagged"));
   BigDecimal rate=total.signum()==0?BigDecimal.ZERO:flagged.multiply(BigDecimal.valueOf(100)).divide(total,4,RoundingMode.HALF_UP);
   List<Map<String,Object>> siteFindings=new ArrayList<>();
   siteFindings.add(finding(sid,CODES[0],dec(aged.get("n")),limits.get(CODES[0]),Map.of("queriesOlderThan14Days",aged.get("n"))));
   siteFindings.add(finding(sid,CODES[1],dec(severe.get("n")),limits.get(CODES[1]),Map.of("unresolvedHighCriticalQueries",severe.get("n"))));
   siteFindings.add(finding(sid,CODES[2],rate,limits.get(CODES[2]),Map.of("flaggedChecks",flagged,"totalChecks",total,"ratePercent",rate)));
   String status=siteFindings.stream().anyMatch(f->"RED".equals(f.get("status")))? "RED":siteFindings.stream().anyMatch(f->"AMBER".equals(f.get("status")))? "AMBER":"GREEN";
   if(status.equals("RED"))red++;else if(status.equals("AMBER"))amber++;else green++;
   for(var f:siteFindings) findings.add(Map.of("siteId",sid,"siteCode",site.get("site_code"),"siteName",site.get("name"),"siteStatus",status,"finding",f));
  }
  String overall=red>0?"RED":amber>0?"AMBER":"GREEN";
  UUID id=jdbc.queryForObject("INSERT INTO rbqm_assessments(study_id,assessed_by,status,site_count,sites_green,sites_amber,sites_red) VALUES(?,?,?,?,?,?,?) RETURNING id",UUID.class,studyId,actor,overall,sites.size(),green,amber,red);
  for(var row:findings){@SuppressWarnings("unchecked") Map<String,Object> f=(Map<String,Object>)row.get("finding");
   jdbc.update("INSERT INTO rbqm_site_findings(assessment_id,study_id,site_id,indicator_code,observed_value,warning_threshold,critical_threshold,status,evidence_json) VALUES(?,?,?,?,?,?,?,?,?::jsonb)",id,studyId,row.get("siteId"),f.get("indicatorCode"),f.get("observedValue"),f.get("warningThreshold"),f.get("criticalThreshold"),f.get("status"),json(f.get("evidence")));
  }
  audit(studyId,actor,"RBQM_ASSESSMENT_CREATED",id,Map.of("status",overall,"sites",sites.size(),"green",green,"amber",amber,"red",red));
  return detail(studyId,id);
 }
 @GetMapping("/assessments") public List<Map<String,Object>> list(@PathVariable UUID studyId,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return jdbc.queryForList("SELECT * FROM rbqm_assessments WHERE study_id=? ORDER BY assessed_at DESC",studyId);}
 @GetMapping("/assessments/{id}") public Map<String,Object> get(@PathVariable UUID studyId,@PathVariable UUID id,Authentication auth){access.requireAccess(studyId,auth.getName(),"READ");return detail(studyId,id);}
 @PostMapping("/assessments/{id}/reviews") @Transactional public Map<String,Object> review(@PathVariable UUID studyId,@PathVariable UUID id,@Valid @RequestBody ReviewRequest r,Authentication auth){
  access.requireAccess(studyId,auth.getName(),"REVIEW"); detail(studyId,id); UUID actor=actor(auth.getName());
  String decision=r.decision().toUpperCase(Locale.ROOT); if(!Set.of("ACKNOWLEDGED","ACTION_REQUIRED").contains(decision))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid review decision");
  jdbc.update("INSERT INTO rbqm_assessment_reviews(assessment_id,study_id,reviewed_by,decision,review_note) VALUES(?,?,?,?,?)",id,studyId,actor,decision,r.reviewNote().trim());
  audit(studyId,actor,"RBQM_ASSESSMENT_REVIEWED",id,Map.of("decision",decision,"note",r.reviewNote().trim())); return detail(studyId,id);
 }
 private Map<String,Object> finding(UUID site,String code,BigDecimal value,Map<String,Object> t,Map<String,Object> evidence){
  BigDecimal w=dec(t.get("warning_threshold")),c=dec(t.get("critical_threshold")); String s=value.compareTo(c)>=0?"RED":value.compareTo(w)>=0?"AMBER":"GREEN";
  return Map.of("siteId",site,"indicatorCode",code,"observedValue",value,"warningThreshold",w,"criticalThreshold",c,"status",s,"evidence",evidence);
 }
 private Map<String,Object> detail(UUID study,UUID id){
  Map<String,Object> h; try{h=jdbc.queryForMap("SELECT a.*,u.email assessed_by_email FROM rbqm_assessments a LEFT JOIN app_users u ON u.id=a.assessed_by WHERE a.id=? AND a.study_id=?",id,study);}
  catch(org.springframework.dao.EmptyResultDataAccessException e){throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Assessment not found");}
  var f=jdbc.queryForList("SELECT f.*,s.site_code,s.name site_name FROM rbqm_site_findings f JOIN trial_sites s ON s.id=f.site_id AND s.study_id=f.study_id WHERE f.assessment_id=? AND f.study_id=? ORDER BY s.site_code,f.indicator_code",id,study);
  var r=jdbc.queryForList("SELECT r.*,u.email reviewer_email FROM rbqm_assessment_reviews r JOIN app_users u ON u.id=r.reviewed_by WHERE r.assessment_id=? AND r.study_id=? ORDER BY r.reviewed_at DESC",id,study);
  return Map.of("assessment",h,"findings",f,"reviews",r);
 }
 private void defaults(UUID study){int[] w={3,1,10},c={6,3,25};for(int i=0;i<3;i++)jdbc.update("INSERT INTO rbqm_thresholds(study_id,indicator_code,warning_threshold,critical_threshold) VALUES(?,?,?,?) ON CONFLICT(study_id,indicator_code) DO NOTHING",study,CODES[i],w[i],c[i]);}
 private List<Map<String,Object>> thresholdRows(UUID study){return jdbc.queryForList("SELECT indicator_code,warning_threshold,critical_threshold,updated_by,updated_at FROM rbqm_thresholds WHERE study_id=? ORDER BY indicator_code",study);}
 private UUID actor(String email){try{return jdbc.queryForObject("SELECT id FROM app_users WHERE lower(email)=lower(?) AND is_active=true",UUID.class,email);}catch(Exception e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Active user not found");}}
 private BigDecimal dec(Object v){return v==null?BigDecimal.ZERO:new BigDecimal(v.toString());}
 private String json(Object o){try{return mapper.writeValueAsString(o);}catch(Exception e){throw new IllegalStateException(e);}}
 private void audit(UUID study,UUID actor,String action,UUID entity,Object data){jdbc.update("INSERT INTO audit_logs(study_id,actor_user_id,action,entity_type,entity_id,after_json) VALUES(?,?,?,'RBQM',?,?::jsonb)",study,actor,action,entity,json(data));}
 public record ThresholdRequest(@NotNull @DecimalMin("0") BigDecimal agedWarning,@NotNull @DecimalMin("0") BigDecimal agedCritical,@NotNull @DecimalMin("0") BigDecimal severeWarning,@NotNull @DecimalMin("0") BigDecimal severeCritical,@NotNull @DecimalMin("0") BigDecimal flaggedWarning,@NotNull @DecimalMin("0") BigDecimal flaggedCritical){}
 public record ReviewRequest(@NotBlank String decision,@NotBlank @Size(max=2000) String reviewNote){}
}