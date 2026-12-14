package com.clinai.security;
import org.springframework.stereotype.Service;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
@Service
public class TotpService {
 private static final String ALPHABET="ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
 private final SecureRandom random=new SecureRandom();
 public String newSecret(){byte[] b=new byte[20];random.nextBytes(b);return base32(b);}
 public String provisioningUri(String secret,String email){return "otpauth://totp/ClinAI:"+email+"?secret="+secret+"&issuer=ClinAI&algorithm=SHA1&digits=6&period=30";}
 public long matchingStep(String secret,String code,Instant now){if(code==null||!code.matches("\\d{6}"))return -1;long current=now.getEpochSecond()/30;for(long step=current-1;step<=current+1;step++)if(code(secret,step).equals(code))return step;return -1;}
 private String code(String secret,long step){try{byte[] key=decode32(secret);Mac mac=Mac.getInstance("HmacSHA1");mac.init(new SecretKeySpec(key,"HmacSHA1"));byte[] h=mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());int o=h[h.length-1]&15;int n=((h[o]&127)<<24)|((h[o+1]&255)<<16)|((h[o+2]&255)<<8)|(h[o+3]&255);return String.format("%06d",n%1_000_000);}catch(Exception e){throw new IllegalStateException(e);}}
 private String base32(byte[] b){StringBuilder s=new StringBuilder();int buffer=0,bits=0;for(byte x:b){buffer=(buffer<<8)|(x&255);bits+=8;while(bits>=5){s.append(ALPHABET.charAt((buffer>>(bits-5))&31));bits-=5;}}if(bits>0)s.append(ALPHABET.charAt((buffer<<(5-bits))&31));return s.toString();}
 private byte[] decode32(String s){java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();int buffer=0,bits=0;for(char c:s.toUpperCase().toCharArray()){int v=ALPHABET.indexOf(c);if(v<0)throw new IllegalArgumentException("Invalid TOTP secret");buffer=(buffer<<5)|v;bits+=5;if(bits>=8){out.write((buffer>>(bits-8))&255);bits-=8;}}return out.toByteArray();}
}