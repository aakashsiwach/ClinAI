package com.clinai.security;
import com.clinai.user.*; import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*; import org.springframework.stereotype.Service;
@Service public class ClinAiUserDetailsService implements UserDetailsService {
private final AppUserRepository users; public ClinAiUserDetailsService(AppUserRepository u){users=u;}
public UserDetails loadUserByUsername(String email){AppUser u=users.findByEmailIgnoreCase(email).orElseThrow(()->new UsernameNotFoundException("User not found"));
return User.withUsername(u.getEmail()).password(u.getPasswordHash()).disabled(!u.isActive()).authorities(u.getRoles().stream().map(r->new SimpleGrantedAuthority("ROLE_"+r.getName())).toList()).build();}
}