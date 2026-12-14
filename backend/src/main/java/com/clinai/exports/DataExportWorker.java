package com.clinai.exports;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
@Component
public class DataExportWorker {
 private final JdbcTemplate jdbc;private final ObjectMapper mapper;private final EncryptedArtifactStore store;
 public DataExportWorker(JdbcTemplate j,ObjectMapper m,EncryptedArtifactStore s){jdbc=j;mapper=m;store=s;}
 @Scheduled(fixedDelayString="${app.exports.poll-ms:5000}") public void process(){expireArtifacts();jdbc.update("UPDATE data_export_jobs SET status=CASE WHEN attempt_count>=3 THEN 'FAILED' ELSE 'REQUESTED' END,error_summary='Recovered stale processing lease',processing_started_at=NULL,completed_at=CASE WHEN attempt_count>=3 THEN now() ELSE completed_at END WHERE status='PROCESSING' AND (processing_started_at IS NULL OR processing_started_at<now()-interval '30 minutes')");List<UUID> jobs=jdbc.query("SELECT id FROM data_export_jobs WHERE status='REQUESTED' AND (next_attempt_at IS NULL OR next_attempt_at<=now()) ORDER BY requested_at LIMIT 5",rs->{List<UUID> ids=new ArrayList<>();while(rs.next())ids.add(rs.getObject(1,UUID.class));return ids;});for(UUID id:jobs){if(jdbc.update("UPDATE data_export_jobs SET status='PROCESSING',attempt_count=attempt_count+1,processing_started_at=now(),next_attempt_at=NULL WHERE id=? AND status='REQUESTED' AND (next_attempt_at IS NULL OR next_attempt_at<=now())",id)==1)processOne(id);}}
 private void expireArtifacts(){List<String> refs=jdbc.query("SELECT storage_reference FROM data_export_jobs WHERE status='COMPLETED' AND expires_at<=now() AND storage_reference IS NOT NULL",(rs,n)->rs.getString(1));for(String ref:refs)store.delete(ref);jdbc.update("UPDATE data_export_jobs SET status='EXPIRED',storage_reference=NULL,download_token_hash=NULL WHERE status='COMPLETED' AND expires_at<=now()");}
 private void processOne(UUID id){try{Map<String,Object> job=jdbc.queryForMap("SELECT id,study_id,export_type,filters_json::text AS filters_json FROM data_export_jobs WHERE id=? AND status='PROCESSING'",id);UUID study=(UUID)job.get("study_id");String type=(String)job.get("export_type");JsonNode filters=mapper.readTree((String)job.get("filters_json"));List<Map<String,Object>> rows=load(study,type,filters);if(rows.size()>50000)throw new IllegalStateException("Export exceeds 50,000 rows; narrow it with participantCode");byte[] csv=csv(rows).getBytes(StandardCharsets.UTF_8);String reference=store.write(id,csv);String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(csv));jdbc.update("UPDATE data_export_jobs SET status='COMPLETED',storage_reference=?,artifact_sha256=?,artifact_size_bytes=?,encryption_key_id='APP_CRYPTO_KEY_V1',record_count=?,completed_at=now(),expires_at=now()+interval '24 hours',processing_started_at=NULL WHERE id=?",reference,sha,csv.length,rows.size(),id); }catch(Exception e){store.delete(id+".bin");Integer attempts=jdbc.queryForObject("SELECT attempt_count FROM data_export_jobs WHERE id=?",Integer.class,id);int n=attempts==null?1:attempts;boolean terminal=n>=3;long delay=30L*(1L<<Math.min(n,5));jdbc.update("UPDATE data_export_jobs SET status=?,completed_at=CASE WHEN ? THEN now() ELSE completed_at END,error_summary=?,processing_started_at=NULL,next_attempt_at=CASE WHEN ? THEN NULL ELSE now()+(? * interval '1 second') END WHERE id=?",terminal?"FAILED":"REQUESTED",terminal,safe(e.getMessage()),terminal,delay,id);}}
 private List<Map<String,Object>> load(UUID study,String type,JsonNode f){String participantCode=f.path("participantCode").asText("");return switch(type){
 case "PARTICIPANTS" -> jdbc.queryForList("SELECT p.id,p.participant_code,p.status,p.site_id,p.created_at FROM participants p WHERE p.study_id=? AND (?='' OR p.participant_code=?) ORDER BY p.participant_code LIMIT 50001",study,participantCode,participantCode);
 case "ECRF_SUBMISSIONS" -> jdbc.queryForList("SELECT id,participant_id,visit_id,form_definition_id,version,submitted_at,data_json::text AS data_json FROM ecrf_submissions WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY submitted_at LIMIT 50001",study,participantCode,study,participantCode);
 case "LAB_RESULTS" -> jdbc.queryForList("SELECT id,participant_id,test_id,result_value,result_text,result_unit,abnormal_flag,status,collection_at FROM laboratory_results WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY collection_at LIMIT 50001",study,participantCode,study,participantCode);
 case "SAFETY_EVENTS" -> jdbc.queryForList("SELECT id,participant_id,verbatim_term,serious,expectedness,investigator_causality,outcome,status,onset_date FROM safety_events WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY onset_date LIMIT 50001",study,participantCode,study,participantCode);
 default -> throw new IllegalArgumentException("Unsupported export type");
 };}
 private String csv(List<Map<String,Object>> rows){
  if(rows.isEmpty())return "no_records\\n";
  List<String> columns=new ArrayList<>(rows.get(0).keySet());
  StringBuilder out=new StringBuilder();
  out.append(String.join(",",columns.stream().map(this::escape).toList())).append('\n');
  for(Map<String,Object> row:rows)out.append(String.join(",",columns.stream().map(k->escape(Objects.toString(row.get(k),""))).toList())).append('\n');
  return out.toString();
 }
 private String escape(String value){
  String safe=value.replace("\r"," ").replace("\n"," ");
  if(!safe.isEmpty()&&"=+-@".indexOf(safe.charAt(0))>=0)safe="'"+safe;
  return "\""+safe.replace("\"","\"\"")+"\"";
 }
 private String safe(String m){if(m==null)return "Export failed";return m.substring(0,Math.min(500,m.length()));}
}