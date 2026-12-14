package com.clinai.security;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Method;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;
class TotpServiceTest {
 @Test void acceptsCurrentTotpAndRejectsMalformedCodes()throws Exception{
  TotpService service=new TotpService();String secret=service.newSecret();long step=Instant.now().getEpochSecond()/30;
  Method method=TotpService.class.getDeclaredMethod("code",String.class,long.class);method.setAccessible(true);
  String code=(String)method.invoke(service,secret,step);
  assertEquals(step,service.matchingStep(secret,code,Instant.now()));
  assertEquals(-1,service.matchingStep(secret,"12AB56",Instant.now()));
 }
}