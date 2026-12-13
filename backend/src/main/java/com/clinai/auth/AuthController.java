package com.clinai.auth;
import com.clinai.security.JwtService; import com.clinai.user.*; import jakarta.validation.Valid; import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus; import org.springframework.security.authentication.*; import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*; import org.springframework.web.server.ResponseStatusException; import java.util.List;
@RestController @RequestMapping("/api/v1/auth") public class AuthController {
private final AppUserRepository users;private final RoleRepository roles;private final PasswordEncoder encoder;private final AuthenticationManager manager;private final JwtService jwt;
public AuthController(AppUserRepository u,RoleRepository r,PasswordEncoder e,AuthenticationManager m,JwtService j){users=u;roles=r;encoder=e;manager=m;jwt=j;}
@PostMapping("/register") @ResponseStatus(HttpStatus.CREATED) public AuthResponse register(@Valid @RequestBody RegisterRequest q){
String email=q.email().trim().toLowerCase();if(users.existsByEmailIgnoreCase(email))throw new ResponseStatusException(HttpStatus.CONFLICT,"Email already registered");
Role role=roles.findByName("DATA_MANAGER").orElseThrow(()->new IllegalStateException("Role migration missing"));
return response(users.save(new AppUser(email,q.displayName().trim(),encoder.encode(q.password()),role)));}
@PostMapping("/login") public AuthResponse login(@Valid @RequestBody LoginRequest q){
try{manager.authenticate(new UsernamePasswordAuthenticationToken(q.email().trim().toLowerCase(),q.password()));}
catch(AuthenticationException e){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid email or password");}
return response(users.findByEmailIgnoreCase(q.email().trim()).orElseThrow());}
private AuthResponse response(AppUser u){return new AuthResponse(jwt.generate(u.getEmail()),"Bearer",u.getEmail(),u.getDisplayName(),u.getRoles().stream().map(Role::getName).toList());}
public record RegisterRequest(@NotBlank @Email String email,@NotBlank @Size(min=2,max=120) String displayName,@NotBlank @Size(min=12,max=72) String password){}
public record LoginRequest(@NotBlank @Email String email,@NotBlank String password){}
public record AuthResponse(String accessToken,String tokenType,String email,String displayName,List<String> roles){}
}