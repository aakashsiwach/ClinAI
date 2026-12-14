package com.clinai.audit;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;
@Service
public class AuditCheckpointVerifier {
 private final byte[] key;
 public AuditCheckpointVerifier(@Value("${app.audit-checkpoint.signing-key:}") String configured){key=configured==null?new byte[0]:configured.getBytes(StandardCharsets.UTF_8);}
 public boolean verify(String receipt,UUID study,long sequence,String eventHash,long timestampMillis,String signature){if(key.length<32||receipt==null||signature==null)return false;try{Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key,"HmacSHA256"));String payload=receipt+"|"+study+"|"+sequence+"|"+eventHash+"|"+timestampMillis;byte[] expected=HexFormat.of().parseHex(HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8))));byte[] actual=HexFormat.of().parseHex(signature.trim());return MessageDigest.isEqual(expected,actual);}catch(Exception e){return false;}}
}
