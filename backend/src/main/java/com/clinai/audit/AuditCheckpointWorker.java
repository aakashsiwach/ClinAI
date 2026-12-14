package com.clinai.audit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.sql.Timestamp;
import java.util.*;

@Component
public class AuditCheckpointWorker {
 private static final Logger log=LoggerFactory.getLogger(AuditCheckpointWorker.class);
 private final JdbcTemplate jdbc;private final RestClient client;private final ObjectMapper mapper;private final String endpoint;private final byte[] key;
 public AuditCheckpointWorker(JdbcTemplate j,RestClient.Builder b,ObjectMapper m,
   @Value("${app.audit-checkpoint.url:}") String endpoint,
   @Value("${app.audit-checkpoint.signing-key:}") String signingKey){jdbc=j;var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());factory.setReadTimeout(Duration.ofSeconds(15));client=b.requestFactory(factory).build();mapper=m;this.endpoint=endpoint;this.key=signingKey==null||signingKey.isBlank()?new byte[0]:signingKey.getBytes(StandardCharsets.UTF_8);}
 @Scheduled(fixedDelayString="${app.audit-checkpoint.poll-ms:60000}") public void checkpoint(){if(endpoint.isBlank()||key.length<32)return;List<UUID> studies=jdbc.query("SELECT id FROM studies ORDER BY id",rs->{List<UUID>x=new ArrayList<>();while(rs.next())x.add(rs.getObject(1,UUID.class));return x;});for(UUID study:studies)sendLatest(study);}
 private void sendLatest(UUID study){try{Map<String,Object> latest=jdbc.queryForMap("""
  SELECT a.chain_sequence,a.event_hash,a.occurred_at
  FROM audit_logs a WHERE a.study_id=? AND a.chain_sequence IS NOT NULL
    AND NOT EXISTS(SELECT 1 FROM audit_checkpoint_receipts c WHERE c.study_id=a.study_id AND c.chain_sequence=a.chain_sequence)
  ORDER BY a.chain_sequence DESC LIMIT 1
 """,study);long seq=((Number)latest.get("chain_sequence")).longValue();String hash=((String)latest.get("event_hash")).trim();Map<String,Object> payload=Map.of("schema","clinai.audit-checkpoint.v1","studyId",study.toString(),"chainSequence",seq,"eventHash",hash,"eventTimestamp",latest.get("occurred_at").toString(),"checkpointCreatedAt",Instant.now().toString());String json=mapper.writeValueAsString(payload);String signature=hmac(json);URI uri=validatedEndpoint();ResponseEntity<String> response=client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).header("X-ClinAI-Signature","sha256="+signature).header("X-ClinAI-Checkpoint-Version","1").header("Idempotency-Key",study+":"+seq).body(json).retrieve().toEntity(String.class);String receipt=response.getHeaders().getFirst("X-Checkpoint-Receipt");if(receipt==null||receipt.isBlank()||receipt.length()>500)throw new IllegalStateException("Checkpoint sink must return a receipt of 1..500 characters");String timestamp=response.getHeaders().getFirst("X-Checkpoint-Timestamp");if(timestamp==null)throw new IllegalStateException("Checkpoint sink did not return X-Checkpoint-Timestamp");Instant externalTime=Instant.parse(timestamp);long timestampMillis=externalTime.toEpochMilli();String receiptSignature=response.getHeaders().getFirst("X-Checkpoint-Signature");String receiptProof=receipt+"|"+study+"|"+seq+"|"+hash+"|"+timestampMillis;if(receiptSignature==null||!java.security.MessageDigest.isEqual(receiptSignature.getBytes(StandardCharsets.US_ASCII),hmac(receiptProof).getBytes(StandardCharsets.US_ASCII)))throw new SecurityException("Checkpoint receipt signature is invalid");jdbc.update("INSERT INTO audit_checkpoint_receipts(study_id,chain_sequence,event_hash,checkpoint_payload,signature,external_receipt,external_timestamp,receipt_signature) VALUES(?,?,?,?::jsonb,?,?,?,?) ON CONFLICT(study_id,chain_sequence) DO NOTHING",study,seq,hash,json,signature,receipt,Timestamp.from(externalTime),receiptSignature);}catch(org.springframework.dao.EmptyResultDataAccessException ignored){}catch(Exception e){log.warn("External audit checkpoint failed for study {}: {}",study,e.getClass().getSimpleName());/* Retry next poll; never advance without a durable signed receipt. */}}
 private URI validatedEndpoint()throws Exception{URI u=URI.create(endpoint);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null)throw new SecurityException("Audit checkpoint sink must use HTTPS");for(InetAddress a:InetAddress.getAllByName(u.getHost()))if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())throw new SecurityException("Private checkpoint sink is not permitted");return u;}
 private String hmac(String payload){try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}
