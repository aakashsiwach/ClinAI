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
    }
}
