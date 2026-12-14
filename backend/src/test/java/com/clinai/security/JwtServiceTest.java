package com.clinai.security;
import org.junit.jupiter.api.Test;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class JwtServiceTest {
 @Test void accessTokensCarryTheirRefreshFamilyId(){JwtService service=new JwtService(Base64.getEncoder().encodeToString(new byte[32]),3600000);UUID family=UUID.randomUUID();String token=service.generate("user@example.test",family);assertEquals("user@example.test",service.extractSubject(token));assertEquals(family,service.extractSessionId(token));assertNotNull(service.extractId(token));assertNotNull(service.extractIssuedAt(token));}
 @Test void rejectsInvalidJwtSecretAndLifetime(){assertThrows(IllegalArgumentException.class,()->new JwtService("not-base64",3600000));assertThrows(IllegalArgumentException.class,()->new JwtService(Base64.getEncoder().encodeToString(new byte[32]),0));}
}
