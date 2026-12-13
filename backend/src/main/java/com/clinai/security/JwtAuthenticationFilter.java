package com.clinai.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final UserDetailsService users;
    private final TokenRevocationService revocations;

    public JwtAuthenticationFilter(JwtService jwt, UserDetailsService users,
                                   TokenRevocationService revocations) {
        this.jwt = jwt;
        this.users = users;
        this.revocations = revocations;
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
                if (!revocations.isRevoked(tokenId)) {
                    UserDetails user = users.loadUserByUsername(jwt.extractSubject(token));
                    if (user.isEnabled()) {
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
