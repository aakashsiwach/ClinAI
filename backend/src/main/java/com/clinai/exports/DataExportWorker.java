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
 @Scheduled(fixedDelayString="${app.exports.poll-ms:5000}") public void process(){List<UUID> jobs=jdbc.query("SELECT id FROM data_export_jobs WHERE status='REQUESTED' ORDER BY requested_at LIMIT 5 FOR UPDATE SKIP LOCKED",rs->{List<UUID> ids=new ArrayList<>();while(rs.next())ids.add(rs.getObject(1,UUID.class));return ids;});for(UUID id:jobs)processOne(id);}
 private void processOne(UUID id){try{Map<String,Object> job=jdbc.queryForMap("UPDATE data_export_jobs SET status='PROCESSING' WHERE id=? AND status='REQUESTED' RETURNING *",id);UUID study=(UUID)job.get("study_id");String type=(String)job.get("export_type");JsonNode filters=mapper.readTree((String)job.get("filters_json"));List<Map<String,Object>> rows=load(study,type,filters);byte[] csv=csv(rows).getBytes(StandardCharsets.UTF_8);String reference=store.write(id,csv);String sha=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(csv));jdbc.update("UPDATE data_export_jobs SET status='COMPLETED',storage_reference=?,artifact_sha256=?,artifact_size_bytes=?,encryption_key_id='APP_CRYPTO_KEY_V1',record_count=?,completed_at=now(),expires_at=now()+interval '24 hours' WHERE id=?",reference,sha,csv.length,rows.size(),id); }catch(Exception e){jdbc.update("UPDATE data_export_jobs SET status='FAILED',completed_at=now(),error_summary=? WHERE id=?",safe(e.getMessage()),id);}}
 private List<Map<String,Object>> load(UUID study,String type,JsonNode f){String participantCode=f.path("participantCode").asText("");return switch(type){
 case "PARTICIPANTS" -> jdbc.queryForList("SELECT p.id,p.participant_code,p.status,p.site_id,p.created_at FROM participants p WHERE p.study_id=? AND (?='' OR p.participant_code=?) ORDER BY p.participant_code",study,participantCode,participantCode);
 case "ECRF_SUBMISSIONS" -> jdbc.queryForList("SELECT id,participant_id,visit_id,form_definition_id,version,status,submitted_at FROM ecrf_submissions WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY submitted_at",study,participantCode,study,participantCode);
 case "LAB_RESULTS" -> jdbc.queryForList("SELECT id,participant_id,test_definition_id,value_numeric,value_text,unit,abnormal_flag,status,measured_at FROM laboratory_results WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY measured_at",study,participantCode,study,participantCode);
 case "SAFETY_EVENTS" -> jdbc.queryForList("SELECT id,participant_id,event_term,seriousness,expectedness,causality,outcome,status,reported_at FROM safety_events WHERE study_id=? AND (?='' OR participant_id IN (SELECT id FROM participants WHERE study_id=? AND participant_code=?)) ORDER BY reported_at",study,participantCode,study,participantCode);
 default -> throw new IllegalArgumentException("Unsupported export type");
 };}
 private String csv(List<Map<String,Object>> rows){if(rows.isEmpty())return "no_records\\n";List<String> columns=new ArrayList<>(rows.get(0).keySet());StringBuilder out=new StringBuilder();out.append(String.join(",",columns.stream().map(this::escape).toList())).append('\\n');for(Map<String,Object> row:rows)out.append(String.join(",",columns.stream().map(k->escape(Objects.toString(row.get(k),""))).toList())).append('\\n');return out.toString();}
 private String escape(String v){return "\\""+v.replace("\\"","\\"\\"").replace("\\r"," ").replace("\\n"," ")+"\\"";}
 private String safe(String m){if(m==null)return "Export failed";return m.substring(0,Math.min(500,m.length()));}
}