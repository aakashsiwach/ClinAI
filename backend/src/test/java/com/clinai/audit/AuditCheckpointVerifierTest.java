package com.clinai.audit;
import org.junit.jupiter.api.Test;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class AuditCheckpointVerifierTest {
 @Test void verifiesReceiptProofBoundToStudySequenceHashAndTimestamp()throws Exception{
  String key="a-long-random-checkpoint-signing-key-value";String receipt="immutable-receipt-123";UUID study=UUID.randomUUID();long sequence=42,timestamp=1760000000000L;String hash="a".repeat(64);
  Mac mac=Mac.getInstance("HmacSHA256");mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
  String proof=HexFormat.of().formatHex(mac.doFinal((receipt+"|"+study+"|"+sequence+"|"+hash+"|"+timestamp).getBytes(StandardCharsets.UTF_8)));
  AuditCheckpointVerifier verifier=new AuditCheckpointVerifier(key);
  assertTrue(verifier.verify(receipt,study,sequence,hash,timestamp,proof));
  assertFalse(verifier.verify(receipt,study,sequence+1,hash,timestamp,proof));
 }
}