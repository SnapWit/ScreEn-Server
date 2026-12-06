package com.snapwit.server.auth;

import com.snapwit.server.common.ApiException;
import com.snapwit.server.common.GoogleProperties;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** Flutter google_sign_in 이 준 ID 토큰을 구글 공개키로 검증한다. */
@Component
public class GoogleTokenVerifier {
    private static final String JWKS = "https://www.googleapis.com/oauth2/v3/certs";

    private final NimbusJwtDecoder decoder;

    public GoogleTokenVerifier(GoogleProperties props) {
        NimbusJwtDecoder d = NimbusJwtDecoder.withJwkSetUri(JWKS).build();
        OAuth2TokenValidator<Jwt> issuer = token -> {
            String iss = token.getIssuer() == null ? "" : token.getIssuer().toString();
            return iss.equals("https://accounts.google.com") || iss.equals("accounts.google.com")
                ? org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success()
                : org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                    new org.springframework.security.oauth2.core.OAuth2Error("invalid_issuer"));
        };
        OAuth2TokenValidator<Jwt> audience = token -> {
            List<String> aud = token.getAudience();
            return aud != null && aud.contains(props.clientId())
                ? org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.success()
                : org.springframework.security.oauth2.core.OAuth2TokenValidatorResult.failure(
                    new org.springframework.security.oauth2.core.OAuth2Error("invalid_audience"));
        };
        d.setJwtValidator(new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefault(), issuer, audience));
        this.decoder = d;
    }

    public Jwt verify(String idToken) {
        try {
            return decoder.decode(idToken);
        } catch (JwtException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "구글 로그인 토큰이 올바르지 않습니다");
        }
    }

    public static String subject(Jwt jwt) { return jwt.getClaimAsString(JwtClaimNames.SUB); }
}
