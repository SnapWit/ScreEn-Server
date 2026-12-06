package com.snapwit.server;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.snapwit.server.auth.TokenService;
import com.snapwit.server.common.JwtProperties;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

class TokenServiceTest {
    @Test
    void issuedTokenCarriesUserId() {
        var props = new JwtProperties("test-secret-test-secret-test-secret-123", 60, 30);
        var key = new SecretKeySpec(props.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var service = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(key)), props);
        var decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();

        UUID id = UUID.randomUUID();
        assertEquals(id.toString(), decoder.decode(service.accessToken(id)).getSubject());
    }
}
