package com.snapwit.server.auth;

import com.snapwit.server.user.Profile;
import com.snapwit.server.user.ProfileRepository;
import jakarta.validation.constraints.NotBlank;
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
    record TokenResponse(String accessToken, String tokenType) {}

    /** POST /api/v1/auth/google { idToken } → 우리 서버의 액세스 토큰. 처음이면 profiles를 만든다. */
    @PostMapping("/google")
    @Transactional
    TokenResponse google(@RequestBody GoogleLoginRequest req) {
        Jwt idToken = google.verify(req.idToken());
        String sub = GoogleTokenVerifier.subject(idToken);
        Profile profile = profiles.findByGoogleSub(sub).orElseGet(() ->
            profiles.save(Profile.ofGoogle(sub, idToken.getClaimAsString("email"), idToken.getClaimAsString("name"))));
        return new TokenResponse(tokens.accessToken(profile.getId()), "Bearer");
    }
}
