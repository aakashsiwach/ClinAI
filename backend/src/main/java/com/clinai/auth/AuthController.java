package com.clinai.auth;

import com.clinai.security.JwtService;
import com.clinai.security.TokenRevocationService;
import com.clinai.user.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final AppUserRepository users;
    private final RoleRepository roles;
    private final PasswordEncoder encoder;
    private final AuthenticationManager manager;
    private final JwtService jwt;
    private final boolean registrationEnabled;
    private final LoginAttemptService loginAttempts;
    private final TokenRevocationService revocations;

    public AuthController(AppUserRepository users, RoleRepository roles, PasswordEncoder encoder,
                          AuthenticationManager manager, JwtService jwt,
                          @Value("${app.auth.registration-enabled:false}") boolean registrationEnabled,
                          LoginAttemptService loginAttempts,
                          TokenRevocationService revocations) {
        this.users = users; this.roles = roles; this.encoder = encoder;
        this.manager = manager; this.jwt = jwt; this.registrationEnabled = registrationEnabled;
        this.loginAttempts = loginAttempts;
        this.revocations = revocations;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AuthResponse register(@Valid @RequestBody RegisterRequest request) {
        if (!registrationEnabled) throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                "Public registration is disabled. Ask a ClinAI administrator for an account.");
        String email = request.email().trim().toLowerCase();
        if (users.existsByEmailIgnoreCase(email))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        Role role = roles.findByName("DATA_MANAGER")
                .orElseThrow(() -> new IllegalStateException("Role migration missing"));
        AppUser saved = users.save(new AppUser(email, request.displayName().trim(),
                encoder.encode(request.password()), role));
        return response(saved);
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest servletRequest) {
        String email = request.email().trim().toLowerCase();
        String remoteAddress = servletRequest.getRemoteAddr();
        if (loginAttempts.isBlocked(email, remoteAddress))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many failed login attempts. Try again later.");
        try { manager.authenticate(new UsernamePasswordAuthenticationToken(email, request.password())); }
        catch (AuthenticationException exception) {
            loginAttempts.recordFailure(email, remoteAddress);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        loginAttempts.recordSuccess(email, remoteAddress);
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));
        return response(user);
    }


    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(org.springframework.security.core.Authentication authentication,
                       HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer "))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bearer token is required");
        String token = header.substring(7);
        try {
            if (!authentication.getName().equalsIgnoreCase(jwt.extractSubject(token)))
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer token");
            revocations.revoke(jwt.extractId(token), jwt.extractExpiration(token));
        } catch (io.jsonwebtoken.JwtException | IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid bearer token");
        }
    }

    private AuthResponse response(AppUser user) {
        return new AuthResponse(jwt.generate(user.getEmail()), "Bearer", user.getEmail(),
                user.getDisplayName(), user.getRoles().stream().map(Role::getName).toList());
    }

    public record RegisterRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 2, max = 120) String displayName,
            @NotBlank @Size(min = 12, max = 72) String password) {}
    public record LoginRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 72) String password) {}
    public record AuthResponse(String accessToken, String tokenType, String email,
            String displayName, List<String> roles) {}
}
