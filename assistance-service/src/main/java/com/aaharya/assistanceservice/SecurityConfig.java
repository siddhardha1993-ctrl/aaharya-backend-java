package com.aaharya.assistanceservice;
import com.aaharya.security.JwtSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
@Configuration
class SecurityConfig {
 @Bean JwtDecoder jwtDecoder(@Value("$"+"{app.jwt-secret}") String secret) { return JwtSupport.decoder(secret); }
 @Bean SecurityFilterChain security(HttpSecurity http,JwtDecoder decoder) throws Exception {
  return http.csrf(c -> c.disable()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
   .authorizeHttpRequests(a -> a.requestMatchers("/internal/analytics/**","/chatbot/**","/virtual-try-on/settings/retention","/actuator/health/**").permitAll().anyRequest().authenticated())
   .oauth2ResourceServer(o -> o.jwt(j -> j.decoder(decoder))).build();
 }
}
