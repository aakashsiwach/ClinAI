package com.clinai.integration;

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
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@Component
public class IntegrationDeliveryWorker {
 private static final Logger log=LoggerFactory.getLogger(IntegrationDeliveryWorker.class);
 private final JdbcTemplate jdbc;private final RestClient client;private final ObjectMapper mapper;private final boolean enabled;private final Set<String> allowedHosts;
 public IntegrationDeliveryWorker(JdbcTemplate j,RestClient.Builder builder,ObjectMapper m,@Value("${app.integrations.delivery-enabled:false}") boolean enabled,@Value("${app.integrations.allowed-hosts:}") String hosts){jdbc=j;var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());factory.setReadTimeout(Duration.ofSeconds(15));client=builder.requestFactory(factory).build();mapper=m;this.enabled=enabled;this.allowedHosts=Arrays.stream(hosts.split(",")).map(String::trim).filter(s->!s.isBlank()).map(String::toLowerCase).collect(java.util.stream.Collectors.toUnmodifiableSet());}
 @Scheduled(fixedDelayString="${app.integrations.poll-ms:5000}") public void deliver(){if(!enabled)return;jdbc.update("UPDATE integration_messages SET status=CASE WHEN attempt_count>=8 THEN 'FAILED' ELSE 'QUEUED' END,next_attempt_at=CASE WHEN attempt_count>=8 THEN NULL ELSE now() END,error_summary='Recovered stale delivery lease',processed_at=CASE WHEN attempt_count>=8 THEN now() ELSE processed_at END WHERE status='PROCESSING' AND last_attempt_at<now()-interval '15 minutes'");List<UUID> ids=jdbc.query("SELECT id FROM integration_messages WHERE status='QUEUED' AND direction='OUTBOUND' AND (next_attempt_at IS NULL OR next_attempt_at<=now()) ORDER BY created_at LIMIT 10",rs->{List<UUID> out=new ArrayList<>();while(rs.next())out.add(rs.getObject(1,UUID.class));return out;});for(UUID id:ids){int claimed=jdbc.update("UPDATE integration_messages SET status='PROCESSING',attempt_count=attempt_count+1,last_attempt_at=now() WHERE id=? AND status='QUEUED'",id);if(claimed==1)send(id);}}
 private void send(UUID id){try{Map<String,Object> row=jdbc.queryForMap("SELECT m.id,m.payload_json::text AS payload_json,m.attempt_count,e.endpoint_url,e.auth_secret_reference,e.format,e.is_active FROM integration_messages m JOIN integration_endpoints e ON e.id=m.endpoint_id AND e.study_id=m.study_id WHERE m.id=?",id);if(!Boolean.TRUE.equals(row.get("is_active")))throw new IllegalStateException("Integration endpoint is inactive");String format=(String)row.get("format");if(!Set.of("JSON","FHIR_R4").contains(format))throw new IllegalStateException("Outbound delivery currently supports JSON and FHIR_R4 formats only");URI uri=validatedUri((String)row.get("endpoint_url"));String secret=resolveSecret((String)row.get("auth_secret_reference"));Object payload=row.get("payload_json");String body=payload instanceof String s?s:mapper.writeValueAsString(payload);ResponseEntity<String> response=client.post().uri(uri).contentType(MediaType.APPLICATION_JSON).header(HttpHeaders.AUTHORIZATION,"Bearer "+secret).header("X-ClinAI-Message-Id",id.toString()).body(body).retrieve().toEntity(String.class);String responseBody=Objects.toString(response.getBody(),"");jdbc.update("UPDATE integration_messages SET status='SENT',response_status=?,response_hash=?,processed_at=now(),error_summary=NULL WHERE id=?",response.getStatusCode().value(),sha(responseBody),id);}catch(Exception e){retry(id,e);}}
 private URI validatedUri(String raw)throws Exception{URI u=URI.create(raw);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null)throw new SecurityException("Only HTTPS destinations are permitted");String host=u.getHost();if(!allowedHosts.contains(host.toLowerCase(Locale.ROOT)))throw new SecurityException("Destination host is not allowlisted");if(host.equalsIgnoreCase("localhost")||host.endsWith(".localhost")||host.endsWith(".local"))throw new SecurityException("Local destinations are not permitted");for(InetAddress a:InetAddress.getAllByName(host)){if(a.isAnyLocalAddress()||a.isLoopbackAddress()||a.isLinkLocalAddress()||a.isSiteLocalAddress()||a.isMulticastAddress())throw new SecurityException("Private or reserved destination is not permitted");}return u;}
 private String resolveSecret(String ref){if(ref==null||!ref.startsWith("env:"))throw new IllegalStateException("Endpoint secret reference must use env:VARIABLE");String name=ref.substring(4);if(!name.matches("[A-Z][A-Z0-9_]{1,127}"))throw new IllegalStateException("Invalid secret environment variable reference");String value=System.getenv(name);if(value==null||value.isBlank())throw new IllegalStateException("Integration credential is unavailable");return value;}
 private void retry(UUID id,Exception e){log.warn("Outbound integration delivery failed for message {}: {}",id,e.getClass().getSimpleName());Integer attempts=jdbc.queryForObject("SELECT attempt_count FROM integration_messages WHERE id=?",Integer.class,id);int n=attempts==null?1:attempts;boolean terminal=n>=8;long delay=Math.min(3600,30L*(1L<<Math.min(n,7)));jdbc.update("UPDATE integration_messages SET status=?,error_summary=?,next_attempt_at=CASE WHEN ? THEN NULL ELSE now()+(? * interval '1 second') END,processed_at=CASE WHEN ? THEN now() ELSE processed_at END WHERE id=?",terminal?"FAILED":"QUEUED",safe(e.getMessage()),terminal,delay,terminal,id);}
 private String safe(String s){return s==null?"Delivery failed":s.substring(0,Math.min(500,s.length()));}
 private String sha(String s){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));}catch(Exception e){throw new IllegalStateException(e);}}
}
