package com.snapwit.server.common;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import com.snapwit.server.admin.AdminKeyFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;

@Configuration
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, AdminKeyFilter adminKeyFilter) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/actuator/health", "/api/v1/auth/**").permitAll()
                .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                // 게스트 가능한 읽기 API (명세서의 "게스트 가능")
                .requestMatchers(HttpMethod.GET, "/api/v1/categories", "/api/v1/cards", "/api/v1/cards/**", "/api/v1/images/*").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/cards/*/view", "/api/v1/cards/*/image-report").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/quiz/today", "/api/v1/sources").permitAll()
                .anyRequest().authenticated())
            .addFilterBefore(adminKeyFilter, BearerTokenAuthenticationFilter.class)
            .oauth2ResourceServer(o -> o.jwt(Customizer.withDefaults()));
        return http.build();
    }

    private static SecretKey key(JwtProperties p) {
        return new SecretKeySpec(p.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    /** 우리 서버가 발급하는 액세스 토큰 서명/검증 (HS256) */
    @Bean
    JwtEncoder jwtEncoder(JwtProperties p) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key(p)));
    }

    @Bean
    JwtDecoder jwtDecoder(JwtProperties p) {
        return NimbusJwtDecoder.withSecretKey(key(p)).macAlgorithm(MacAlgorithm.HS256).build();
    }

    /** 보안 체인 안에서만 돌게 하고, 서블릿 필터로 한 번 더 등록되지 않게 한다. */
    @Bean
    FilterRegistrationBean<AdminKeyFilter> adminKeyFilterRegistration(AdminKeyFilter f) {
        FilterRegistrationBean<AdminKeyFilter> r = new FilterRegistrationBean<>(f);
        r.setEnabled(false);
        return r;
    }
}
