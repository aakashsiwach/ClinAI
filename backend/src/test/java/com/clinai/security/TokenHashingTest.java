package com.clinai.security;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class TokenHashingTest {
 @Test void hashesTokensAndGeneratesUnpredictableOpaqueValues(){assertEquals("2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",TokenHashing.hash("hello"));String a=TokenHashing.randomToken(),b=TokenHashing.randomToken();assertNotEquals(a,b);assertEquals(43,a.length());}
}