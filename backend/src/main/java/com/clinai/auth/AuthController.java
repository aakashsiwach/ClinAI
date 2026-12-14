package com.clinai.auth;

import com.clinai.security.*;
import com.clinai.user.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.util.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
 private final AppUserRepository users;private final RoleRepository roles;private final PasswordEncoder encoder;
 private final AuthenticationManager manager;private final JwtService jwt;private final boolean registrationEnabled;
 private final LoginAttemptService loginAttempts;private final TokenRevocationService revocations;
 private final MfaService mfa;private final TotpService totp;private final RefreshTokenService refresh;private final PasswordResetService passwordReset;
 public AuthController(AppUserRepository users,RoleRepository roles,PasswordEncoder encoder,AuthenticationManager manager,
   JwtService jwt,@Value("${app.auth.registration-enabled:false}") boolean registrationEnabled,
   LoginAttemptService loginAttempts,TokenRevocationService revocations,MfaService mfa,TotpService totp,
   RefreshTokenService refresh,PasswordResetService passwordReset){
  this.users=users;this.roles=roles;this.encoder=encoder;this.manager=manager;this.jwt=jwt;
  this.registrationEnabled=registrationEnabled;this.loginAttempts=loginAttempts;this.revocations=revocations;
  this.mfa=mfa;this.totp=totp;this.refresh=refresh;this.passwordReset=passwordReset;
 }
 @PostMapping("/register") @ResponseStatus(HttpStatus.CREATED)
 public AuthResponse register(@Valid @RequestBody RegisterRequest request){
  if(!registrationEnabled)throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Public registration is disabled. Ask a ClinAI administrator for an account.");
  String email=request.email().trim().toLowerCase(Locale.ROOT);
  if(users.existsByEmailIgnoreCase(email))throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
  Role role=roles.findByName("DATA_MANAGER").orElseThrow(()->new IllegalStateException("Role migration missing"));
  return response(users.save(new AppUser(email,request.displayName().trim(),encoder.encode(request.password()),role)));
 }
 @PostMapping("/login")
 public AuthResponse login(@Valid @RequestBody LoginRequest request,HttpServletRequest servletRequest){
  String email=request.email().trim().toLowerCase(Locale.ROOT),ip=servletRequest.getRemoteAddr();
  if(loginAttempts.isBlocked(email,ip))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many failed login attempts. Try again later.");
  try{manager.authenticate(new UsernamePasswordAuthenticationToken(email,request.password()));}
  catch(AuthenticationException ex){loginAttempts.recordFailure(email,ip);throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password");}
  AppUser user=users.findByEmailIgnoreCase(email).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid credentials"));
  if(mfa.enabled(user.getId())){String challenge=TokenHashing.randomToken();mfa.createChallenge(user.getId(),challenge);return new AuthResponse(null,"Bearer",user.getEmail(),user.getDisplayName(),user.getRoles().stream().map(Role::getName).toList(),null,true,challenge);}
  loginAttempts.recordSuccess(email,ip);return response(user);
 }
 @PostMapping("/mfa/enroll")
 public Map<String,String> enroll(@Valid @RequestBody PasswordReauth request,Authentication auth,HttpServletRequest servletRequest){AppUser user=current(auth);reauthenticate(user,request.password(),servletRequest);String secret=mfa.beginEnrollment(user.getId());return Map.of("secret",secret,"otpauthUri",totp.provisioningUri(secret,user.getEmail()),"note","Store the secret in an authenticator app. MFA remains disabled until verified.");}
 @PostMapping("/mfa/enable")
 public Map<String,String> enable(@Valid @RequestBody MfaEnableRequest request,Authentication auth,HttpServletRequest servletRequest){AppUser user=current(auth);reauthenticate(user,request.password(),servletRequest);if(!mfa.enable(user.getId(),request.code()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid or expired authenticator code");return Map.of("status","ENABLED");}
 @PostMapping("/mfa/verify")
 public AuthResponse verifyMfa(@Valid @RequestBody MfaChallenge request,HttpServletRequest servletRequest){UUID challengeUser=mfa.userForChallenge(request.challengeToken());if(challengeUser==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid or expired MFA challenge");AppUser candidate=users.findById(challengeUser).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User unavailable"));String ip=servletRequest.getRemoteAddr();if(loginAttempts.isBlocked(candidate.getEmail(),ip))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many failed MFA attempts. Try again later.");UUID userId=mfa.verifyChallenge(request.challengeToken(),request.code());if(userId==null){loginAttempts.recordFailure(candidate.getEmail(),ip);throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid or expired MFA challenge");}loginAttempts.recordSuccess(candidate.getEmail(),ip);AppUser user=users.findById(userId).filter(AppUser::isActive).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User unavailable"));return response(user);}
 @PostMapping("/refresh")
 public AuthResponse refresh(@Valid @RequestBody RefreshRequest request){RefreshTokenService.Rotation rotation=refresh.rotate(request.refreshToken());if(rotation==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid refresh token; token family may have been revoked");AppUser user=users.findById(rotation.userId()).filter(AppUser::isActive).orElseThrow(()->{refresh.revokeFamily(rotation.familyId());return new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User unavailable");});return response(user,rotation.familyId(),rotation.refreshToken());}
 @PostMapping("/password-reset/request") @ResponseStatus(HttpStatus.ACCEPTED)
 public Map<String,String> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request){passwordReset.request(request.email().trim().toLowerCase(Locale.ROOT));return Map.of("message","If the account exists, password reset instructions have been sent.");}
 @PostMapping("/password-reset/confirm")
 public Map<String,String> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirm request){if(!passwordReset.reset(request.token(),request.newPassword()))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid or expired password reset token");return Map.of("status","PASSWORD_UPDATED");}
 @PostMapping("/logout") @ResponseStatus(HttpStatus.NO_CONTENT)
 public void logout(Authentication authentication,HttpServletRequest request,@RequestBody(required=false) LogoutRequest body){
  String header=request.getHeader("Authorization");if(header==null||!header.startsWith("Bearer "))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Bearer token is required");
  String token=header.substring(7);try{if(!authentication.getName().equalsIgnoreCase(jwt.extractSubject(token)))throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid bearer token");revocations.revoke(jwt.extractId(token),jwt.extractExpiration(token));}catch(io.jsonwebtoken.JwtException|IllegalArgumentException ex){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid bearer token");}
  refresh.revokeFamily(jwt.extractSessionId(token));
 }
 private AppUser current(Authentication auth){return users.findByEmailIgnoreCase(auth.getName()).filter(AppUser::isActive).orElseThrow(()->new ResponseStatusException(HttpStatus.UNAUTHORIZED,"User unavailable"));}
 private void reauthenticate(AppUser user,String password,HttpServletRequest request){String ip=request==null?"mfa-reauth":request.getRemoteAddr();if(loginAttempts.isBlocked(user.getEmail(),ip))throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Too many reauthentication attempts");try{manager.authenticate(new UsernamePasswordAuthenticationToken(user.getEmail(),password));loginAttempts.recordSuccess(user.getEmail(),ip);}catch(AuthenticationException e){loginAttempts.recordFailure(user.getEmail(),ip);throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Password reauthentication failed");}}
 private AuthResponse response(AppUser user){UUID family=UUID.randomUUID();return response(user,family,refresh.issue(user.getId(),family));}
 private AuthResponse response(AppUser user,UUID family,String refreshToken){String accessToken=jwt.generate(user.getEmail(),family);return new AuthResponse(accessToken,"Bearer",user.getEmail(),user.getDisplayName(),user.getRoles().stream().map(Role::getName).toList(),refreshToken,false,null);}
 public record RegisterRequest(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(min=2,max=120) String displayName,@NotBlank @Size(min=12,max=72) String password){}
 public record LoginRequest(@NotBlank @Email @Size(max=254) String email,@NotBlank @Size(max=72) String password){}
 public record PasswordReauth(@NotBlank @Size(max=72) String password){}
 public record MfaEnableRequest(@NotBlank @Size(max=72) String password,@NotBlank @Pattern(regexp="\\d{6}") String code){}
 public record MfaCode(@NotBlank @Pattern(regexp="\\d{6}") String code){}
 public record MfaChallenge(@NotBlank String challengeToken,@NotBlank @Pattern(regexp="\\d{6}") String code){}
 public record RefreshRequest(@NotBlank String refreshToken){}
 public record PasswordResetRequest(@NotBlank @Email String email){}
 public record PasswordResetConfirm(@NotBlank String token,@NotBlank @Size(min=12,max=72) String newPassword){}
 public record LogoutRequest(String refreshToken){}
 public record AuthResponse(String accessToken,String tokenType,String email,String displayName,List<String> roles,String refreshToken,boolean mfaRequired,String challengeToken){}
}
