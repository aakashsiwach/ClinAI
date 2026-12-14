package com.clinai.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import io.jsonwebtoken.Claims;

@Service
public class JwtService {
    private final SecretKey key;
    private final long expiration;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.expiration-ms:3600000}") long expiration) {
        if (expiration < 1_000 || expiration > 86_400_000)
            throw new IllegalArgumentException("JWT expiration must be between 1 second and 24 hours");
        byte[] decoded;
        try { decoded = Base64.getDecoder().decode(secret); }
        catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("JWT_SECRET must be valid Base64 encoding of at least 32 bytes");
        }
        if (decoded.length < 32)
            throw new IllegalArgumentException("JWT_SECRET must decode to at least 32 bytes");
        this.key = Keys.hmacShaKeyFor(decoded);
        this.expiration = expiration;
    }

    public String generate(String subject) {
        return generate(subject, null);
    }

    public String generate(String subject, UUID sessionId) {
        Date now = new Date();
        var builder = Jwts.builder().id(UUID.randomUUID().toString()).subject(subject).issuedAt(now)
                .expiration(new Date(now.getTime() + expiration));
        if (sessionId != null) builder.claim("sid", sessionId.toString());
        return builder.signWith(key).compact();
    }

    private Claims claims(String token) {
        return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
    }

    public String extractSubject(String token) {
        return claims(token).getSubject();
    }

    public UUID extractId(String token) {
        return UUID.fromString(claims(token).getId());
    }

    public Date extractExpiration(String token) {
        return claims(token).getExpiration();
    }
    public Date extractIssuedAt(String token) { return claims(token).getIssuedAt(); }\n\n    public UUID extractSessionId(String token) { String id=claims(token).get("sid",String.class); return id==null?null:UUID.fromString(id); }
}
