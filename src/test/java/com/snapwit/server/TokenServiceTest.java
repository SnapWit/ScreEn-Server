package com.snapwit.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import com.snapwit.server.auth.TokenService;
import com.snapwit.server.common.JwtProperties;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;
import com.snapwit.server.common.SecurityConfig;
import org.springframework.mock.web.MockHttpServletRequest;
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

    private static final JwtProperties PROPS = new JwtProperties("test-secret-test-secret-test-secret-123", 60, 30);
    private static final SecretKeySpec KEY = new SecretKeySpec(PROPS.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    private static final TokenService SERVICE = new TokenService(new NimbusJwtEncoder(new ImmutableSecret<>(KEY)), PROPS);
    private static final NimbusJwtDecoder DECODER = NimbusJwtDecoder.withSecretKey(KEY).macAlgorithm(MacAlgorithm.HS256).build();

    private static String resolve(String token) {
        var req = new MockHttpServletRequest();
        if (token != null) req.addHeader("Authorization", "Bearer " + token);
        return SecurityConfig.lenientResolver(DECODER).resolve(req);
    }

    @Test
    void refreshTokenRoundTripsAndAccessTokenIsRejectedAsRefresh() {
        UUID id = UUID.randomUUID();
        assertEquals(Optional.of(id), SERVICE.parseRefresh(SERVICE.refreshToken(id)));
        assertEquals(Optional.empty(), SERVICE.parseRefresh(SERVICE.accessToken(id)));
        assertEquals(Optional.empty(), SERVICE.parseRefresh("garbage"));
    }

    @Test
    void invalidOrRefreshBearerIsIgnoredSoPublicApisStayOpen() {
        UUID id = UUID.randomUUID();
        String access = SERVICE.accessToken(id);
        assertEquals(access, resolve(access));
        assertNull(resolve("not-a-jwt"));
        assertNull(resolve(SERVICE.refreshToken(id)));
        assertNull(resolve(null));
    }
}
