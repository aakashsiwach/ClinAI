package com.clinai.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserDetailsService users;
    private final TokenRevocationService revocations;
    private final JdbcTemplate jdbc;

    public JwtAuthenticationFilter(JwtService jwt, UserDetailsService users,
                                   TokenRevocationService revocations, JdbcTemplate jdbc) {
        this.jwt = jwt;
        this.users = users;
        this.revocations = revocations;
        this.jdbc = jdbc;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            try {
                String token = header.substring(7);
                var tokenId = jwt.extractId(token);
                var sessionId = jwt.extractSessionId(token);
                Boolean sessionActive = sessionId == null ? false : jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM refresh_tokens WHERE family_id=? AND revoked_at IS NULL AND expires_at>now())",
                        Boolean.class, sessionId);
                if (!revocations.isRevoked(tokenId) && Boolean.TRUE.equals(sessionActive)) {
                    UserDetails user = users.loadUserByUsername(jwt.extractSubject(token));
                    Boolean passwordCurrent = jdbc.queryForObject("SELECT password_changed_at IS NULL OR password_changed_at <= ? FROM app_users WHERE lower(email)=lower(?) AND is_active=true", Boolean.class, jwt.extractIssuedAt(token), jwt.extractSubject(token));
                    if (user.isEnabled() && Boolean.TRUE.equals(passwordCurrent)) {
                        var authentication = new UsernamePasswordAuthenticationToken(
                                user, null, user.getAuthorities());
                        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(req));
                        SecurityContextHolder.getContext().setAuthentication(authentication);
                    }
                }
            } catch (RuntimeException ignored) {
                // Invalid, expired, revoked or unverifiable tokens remain unauthenticated.
            }
        }
        chain.doFilter(req, res);
    }
}
