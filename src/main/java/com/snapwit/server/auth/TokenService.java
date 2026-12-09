package com.snapwit.server.auth;

import com.snapwit.server.common.JwtProperties;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

@Service
public class TokenService {
    private final JwtEncoder encoder;
    private final JwtProperties props;
    private final JwtDecoder rawDecoder;

    public TokenService(JwtEncoder encoder, JwtProperties props) {
        this.encoder = encoder;
        this.props = props;
        this.rawDecoder = NimbusJwtDecoder.withSecretKey(new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"))
            .macAlgorithm(MacAlgorithm.HS256).build();
    }

    public String accessToken(UUID userId) {
        return issue(userId, "access", ChronoUnit.MINUTES, props.accessTtlMinutes());
    }

    /** 액세스 토큰이 만료돼도 다시 받을 수 있게 하는 긴 수명 토큰. API 호출에는 쓸 수 없다. */
    public String refreshToken(UUID userId) {
        return issue(userId, "refresh", ChronoUnit.DAYS, props.refreshTtlDays());
    }

    /** 유효한 리프레시 토큰이면 사용자 id, 아니면 빈 값. */
    public Optional<UUID> parseRefresh(String token) {
        try {
            Jwt jwt = rawDecoder.decode(token);
            if (!"refresh".equals(jwt.getClaimAsString("typ"))) return Optional.empty();
            return Optional.of(UUID.fromString(jwt.getSubject()));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private String issue(UUID userId, String type, ChronoUnit unit, long amount) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("snapwit")
            .subject(userId.toString())
            .claim("typ", type)
            .issuedAt(now)
            .expiresAt(now.plus(amount, unit))
            .build();
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    }
}
