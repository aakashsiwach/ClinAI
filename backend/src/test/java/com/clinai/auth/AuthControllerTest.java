package com.clinai.auth;

import com.clinai.security.JwtService;
import com.clinai.security.TokenRevocationService;
import com.clinai.user.AppUserRepository;
import com.clinai.user.RoleRepository;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AuthControllerTest {
    @Test
    void publicRegistrationIsDeniedWhenFeatureFlagIsDisabled() {
        AppUserRepository users = mock(AppUserRepository.class);
        RoleRepository roles = mock(RoleRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuthenticationManager manager = mock(AuthenticationManager.class);
        JwtService jwt = mock(JwtService.class);
        LoginAttemptService loginAttempts = mock(LoginAttemptService.class);
        TokenRevocationService revocations = mock(TokenRevocationService.class);
        AuthController controller = new AuthController(users, roles, encoder, manager, jwt, false, loginAttempts, revocations);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.register(new AuthController.RegisterRequest(
                        "demo@example.test", "Demo User", "a-long-demo-password")));
        assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        verifyNoInteractions(users, roles, encoder);
    
    @Test
    void blockedLoginIsRejectedBeforePasswordAuthentication() {
        AppUserRepository users = mock(AppUserRepository.class);
        RoleRepository roles = mock(RoleRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuthenticationManager manager = mock(AuthenticationManager.class);
        JwtService jwt = mock(JwtService.class);
        LoginAttemptService loginAttempts = mock(LoginAttemptService.class);
        TokenRevocationService revocations = mock(TokenRevocationService.class);
        AuthController controller = new AuthController(users, roles, encoder, manager, jwt,
                false, loginAttempts, revocations);
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("203.0.113.1");
        when(loginAttempts.isBlocked("user@example.test", "203.0.113.1")).thenReturn(true);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.login(new AuthController.LoginRequest(
                        "User@example.test", "incorrect-password"), request));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, error.getStatusCode());
        verifyNoInteractions(manager, users);
    }

    @Test
    void failedPasswordAuthenticationIncrementsLoginBuckets() {
        AppUserRepository users = mock(AppUserRepository.class);
        RoleRepository roles = mock(RoleRepository.class);
        PasswordEncoder encoder = mock(PasswordEncoder.class);
        AuthenticationManager manager = mock(AuthenticationManager.class);
        JwtService jwt = mock(JwtService.class);
        LoginAttemptService loginAttempts = mock(LoginAttemptService.class);
        TokenRevocationService revocations = mock(TokenRevocationService.class);
        AuthController controller = new AuthController(users, roles, encoder, manager, jwt,
                false, loginAttempts, revocations);
        jakarta.servlet.http.HttpServletRequest request = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(request.getRemoteAddr()).thenReturn("203.0.113.1");
        doThrow(new org.springframework.security.authentication.BadCredentialsException("bad credentials"))
                .when(manager).authenticate(any());

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> controller.login(new AuthController.LoginRequest(
                        "User@example.test", "incorrect-password"), request));

        assertEquals(HttpStatus.UNAUTHORIZED, error.getStatusCode());
        verify(loginAttempts).recordFailure("user@example.test", "203.0.113.1");
    }
}
}
