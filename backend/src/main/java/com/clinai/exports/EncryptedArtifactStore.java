package com.clinai.exports;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;
@Service
public class EncryptedArtifactStore {
 private final Path root;private final byte[] key;private final SecureRandom random=new SecureRandom();
 public EncryptedArtifactStore(@Value("${app.exports.storage-path:./var/exports}") String path,@Value("${app.crypto.key}") String encoded){try{root=Paths.get(path).toAbsolutePath().normalize();Files.createDirectories(root);try{Files.setPosixFilePermissions(root,java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"));}catch(UnsupportedOperationException ignored){}key=Base64.getDecoder().decode(encoded);if(key.length!=32)throw new IllegalArgumentException("APP_CRYPTO_KEY must decode to 32 bytes");}catch(Exception e){throw new IllegalArgumentException("Could not initialize encrypted export storage",e);}}
 public String write(UUID id,byte[] plaintext){try{byte[] nonce=new byte[12];random.nextBytes(nonce);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));byte[] ciphertext=c.doFinal(plaintext);byte[] output=new byte[nonce.length+ciphertext.length];System.arraycopy(nonce,0,output,0,nonce.length);System.arraycopy(ciphertext,0,output,nonce.length,ciphertext.length);Path target=root.resolve(id+".bin").normalize();if(!target.getParent().equals(root))throw new SecurityException("Invalid artifact path");Files.write(target,output,StandardOpenOption.CREATE,StandardOpenOption.TRUNCATE_EXISTING);try{Files.setPosixFilePermissions(target,java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));}catch(UnsupportedOperationException ignored){}return id+".bin";}catch(Exception e){throw new IllegalStateException("Could not store encrypted export",e);}}
 public byte[] read(String reference){try{if(reference==null||!reference.matches("[0-9a-fA-F-]{36}\\.bin"))throw new SecurityException("Invalid artifact reference");Path target=root.resolve(reference).normalize();if(!target.getParent().equals(root))throw new SecurityException("Invalid artifact path");byte[] input=Files.readAllBytes(target);byte[] nonce=Arrays.copyOfRange(input,0,12),ciphertext=Arrays.copyOfRange(input,12,input.length);Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));return c.doFinal(ciphertext);}catch(Exception e){throw new IllegalStateException("Could not read encrypted export",e);}}
 public void delete(String reference){try{if(reference!=null&&reference.matches("[0-9a-fA-F-]{36}\\.bin"))Files.deleteIfExists(root.resolve(reference).normalize());}catch(Exception ignored){}}
}