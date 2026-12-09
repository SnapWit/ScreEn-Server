package com.snapwit.server.auth;

import com.snapwit.server.common.ApiException;
import com.snapwit.server.user.Profile;
import com.snapwit.server.user.ProfileRepository;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {
    private final GoogleTokenVerifier google;
    private final ProfileRepository profiles;
    private final TokenService tokens;

    public AuthController(GoogleTokenVerifier google, ProfileRepository profiles, TokenService tokens) {
        this.google = google;
        this.profiles = profiles;
        this.tokens = tokens;
    }

    record GoogleLoginRequest(@NotBlank String idToken) {}
    record RefreshRequest(@NotBlank String refreshToken) {}
    record TokenResponse(String accessToken, String refreshToken, String tokenType) {}

    /** POST /api/v1/auth/google { idToken } → 우리 서버의 액세스 토큰. 처음이면 profiles를 만든다. */
    @PostMapping("/google")
    @Transactional
    TokenResponse google(@RequestBody GoogleLoginRequest req) {
        Jwt idToken = google.verify(req.idToken());
        String sub = GoogleTokenVerifier.subject(idToken);
        Profile profile = profiles.findByGoogleSub(sub).orElseGet(() ->
            profiles.save(Profile.ofGoogle(sub, idToken.getClaimAsString("email"), idToken.getClaimAsString("name"))));
        return pair(profile.getId());
    }

    /** POST /api/v1/auth/refresh { refreshToken } → 새 액세스·리프레시 토큰. 만료되거나 탈퇴한 계정이면 401. */
    @PostMapping("/refresh")
    TokenResponse refresh(@RequestBody RefreshRequest req) {
        var id = tokens.parseRefresh(req.refreshToken())
            .filter(profiles::existsById)
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"));
        return pair(id);
    }

    private TokenResponse pair(java.util.UUID id) {
        return new TokenResponse(tokens.accessToken(id), tokens.refreshToken(id), "Bearer");
    }
}
