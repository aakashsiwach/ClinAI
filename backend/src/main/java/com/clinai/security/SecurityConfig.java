package com.clinai.security;
import org.springframework.context.annotation.*; import org.springframework.security.authentication.*; import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration; import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.http.SessionCreationPolicy; import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService; import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder; import org.springframework.security.web.*; import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
@Configuration @EnableMethodSecurity public class SecurityConfig {
@Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder(12);}
@Bean AuthenticationProvider authenticationProvider(UserDetailsService u,PasswordEncoder p){DaoAuthenticationProvider a=new DaoAuthenticationProvider();a.setUserDetailsService(u);a.setPasswordEncoder(p);return a;}
@Bean AuthenticationManager authenticationManager(AuthenticationConfiguration c)throws Exception{return c.getAuthenticationManager();}
@Bean SecurityFilterChain filterChain(HttpSecurity h,JwtAuthenticationFilter f,AuthenticationProvider p)throws Exception{
return h.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).authenticationProvider(p)
.authorizeHttpRequests(a->a.requestMatchers("/api/v1/auth/logout","/api/v1/auth/mfa/enroll","/api/v1/auth/mfa/enable").authenticated().requestMatchers("/api/v1/auth/**","/actuator/health").permitAll().anyRequest().authenticated())
.addFilterBefore(f,UsernamePasswordAuthenticationFilter.class).build();}
}