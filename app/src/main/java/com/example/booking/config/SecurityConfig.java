package com.example.booking.config;

import com.example.booking.repository.UserRepository;
import com.example.booking.common.error.ApiErrorCode;
import com.example.booking.common.error.ApiErrorHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

@Configuration
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService users(UserRepository repository) {
        return username -> repository.findByUsername(username)
                .map(user -> User.withUsername(user.getUsername()).password(user.getPassword())
                        .roles(user.getRole()).build())
                .orElseThrow(() -> new UsernameNotFoundException("회원 정보를 찾을 수 없습니다."));
    }

    @Bean
    AuthenticationManager authenticationManager(UserDetailsService users, BCryptPasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }

    @Bean
    HttpSessionSecurityContextRepository sessions() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http, HttpSessionSecurityContextRepository sessions,
                                 ObjectMapper mapper) throws Exception {
        // JSON 인증과 세션 권한 처리
        return http.securityContext(c -> c.securityContextRepository(sessions))
                .csrf(c -> c.ignoringRequestMatchers("/auth/signup", "/auth/login")
                        .requireCsrfProtectionMatcher(request ->
                                !java.util.Set.of("GET", "HEAD", "OPTIONS", "TRACE").contains(request.getMethod())
                                        && org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication() != null))
                .requestCache(c -> c.disable())
                .logout(c -> c.disable())
                .authorizeHttpRequests(c -> c
                        .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/", "/index.html", "/booking.css", "/booking-theme.js", "/booking.js", "/resources.js", "/reservations.js", "/booking-error.js", "/booking-error.html", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs", "/v3/api-docs/**", "/error/401", "/error/403", "/error/404", "/error/500", "/api/version", "/actuator/health", "/api/files", "/api/files/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/signup", "/auth/login", "/api/files/upload").permitAll()
                        .requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(c -> c
                        .authenticationEntryPoint((req, res, ex) -> ApiErrorHandler.writeSecurityError(mapper, req, res, ApiErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((req, res, ex) -> ApiErrorHandler.writeSecurityError(mapper, req, res, ApiErrorCode.ACCESS_DENIED)))
                .build();
    }
}
