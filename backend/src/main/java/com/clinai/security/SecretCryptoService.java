package com.clinai.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.util.Base64;

@Service
public class SecretCryptoService {
    private final byte[] key;
    private final SecureRandom random = new SecureRandom();
    public SecretCryptoService(@Value("${app.crypto.key}") String encoded) {
        try { key = Base64.getDecoder().decode(encoded); }
        catch (IllegalArgumentException e) { throw new IllegalArgumentException("APP_CRYPTO_KEY must be Base64"); }
        if (key.length != 32) throw new IllegalArgumentException("APP_CRYPTO_KEY must decode to 32 bytes");
    }
    public String encrypt(String value) {
        try {
            byte[] nonce = new byte[12]; random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            byte[] encrypted=cipher.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] combined=new byte[nonce.length+encrypted.length];
            System.arraycopy(nonce,0,combined,0,nonce.length);System.arraycopy(encrypted,0,combined,nonce.length,encrypted.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch(Exception e){throw new IllegalStateException("Could not encrypt secret",e);}
    }
    public String decrypt(String value) {
        try {
            byte[] combined=Base64.getDecoder().decode(value);byte[] nonce=java.util.Arrays.copyOfRange(combined,0,12);
            byte[] encrypted=java.util.Arrays.copyOfRange(combined,12,combined.length);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            return new String(cipher.doFinal(encrypted),java.nio.charset.StandardCharsets.UTF_8);
        } catch(Exception e){throw new IllegalStateException("Could not decrypt secret",e);}
    }
}