package com.aaharya.platformservice;

import com.aaharya.security.JwtSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

@Configuration
public class SecurityConfig {
    @Bean JwtDecoder jwtDecoder(@Value("${app.jwt-secret}") String secret) { return JwtSupport.decoder(secret); }
    @Bean JwtEncoder jwtEncoder(@Value("${app.jwt-secret}") String secret) { return JwtSupport.encoder(secret); }
    @Bean BCryptPasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
    @Bean SecurityFilterChain security(HttpSecurity http, JwtDecoder decoder) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers( "/actuator/health/**").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET,"/","/health").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET,"/app-config/android-version").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST,"/api/contact").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.decoder(decoder))).build();
    }
}
