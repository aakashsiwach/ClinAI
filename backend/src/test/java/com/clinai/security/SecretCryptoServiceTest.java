package com.clinai.security;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import static org.junit.jupiter.api.Assertions.*;
class SecretCryptoServiceTest {
 @Test void encryptsAndDecryptsSecretsWithAuthenticatedEncryption(){SecretCryptoService service=new SecretCryptoService(Base64.getEncoder().encodeToString(new byte[32]));String cipher=service.encrypt("JBSWY3DPEHPK3PXP");assertNotEquals("JBSWY3DPEHPK3PXP",cipher);assertEquals("JBSWY3DPEHPK3PXP",service.decrypt(cipher));}
 @Test void rejectsTamperedCiphertext(){SecretCryptoService service=new SecretCryptoService(Base64.getEncoder().encodeToString(new byte[32]));String cipher=service.encrypt("secret");byte[] b=Base64.getDecoder().decode(cipher);b[b.length-1]^=1;String tampered=Base64.getEncoder().encodeToString(b);assertThrows(IllegalStateException.class,()->service.decrypt(tampered));}
}