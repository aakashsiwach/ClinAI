package com.clinai.exports;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.Base64;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
class EncryptedArtifactStoreTest {
 @TempDir Path temp;
 @Test void persistsOnlyEncryptedBytesAndReadsAuthenticatedArtifact(){EncryptedArtifactStore store=new EncryptedArtifactStore(temp.toString(),Base64.getEncoder().encodeToString(new byte[32]));UUID id=UUID.randomUUID();byte[] plain="participant_code,status\nP-001,SCREENING\n".getBytes(java.nio.charset.StandardCharsets.UTF_8);String ref=store.write(id,plain);assertEquals(id+".bin",ref);assertFalse(new String(read(temp.resolve(ref))).contains("P-001"));assertArrayEquals(plain,store.read(ref));}
 @Test void rejectsTamperedArtifact(){EncryptedArtifactStore store=new EncryptedArtifactStore(temp.toString(),Base64.getEncoder().encodeToString(new byte[32]));UUID id=UUID.randomUUID();String ref=store.write(id,"secret".getBytes());Path path=temp.resolve(ref);byte[] bytes=read(path);bytes[bytes.length-1]^=1;try{Files.write(path,bytes);}catch(Exception e){fail(e);}assertThrows(IllegalStateException.class,()->store.read(ref));}
 private byte[] read(Path p){try{return Files.readAllBytes(p);}catch(Exception e){throw new AssertionError(e);}}
}
