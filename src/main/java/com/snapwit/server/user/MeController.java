package com.snapwit.server.user;

import com.snapwit.server.common.ApiException;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/me")
public class MeController {
    private final ProfileRepository profiles;

    public MeController(ProfileRepository profiles) { this.profiles = profiles; }

    record MeResponse(UUID id, String displayName, String email, boolean historyPaused) {}

    @GetMapping
    MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        Profile p = profiles.findById(UUID.fromString(jwt.getSubject()))
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"));
        return new MeResponse(p.getId(), p.getDisplayName(), p.getEmail(), p.isHistoryPaused());
    }

    @PatchMapping
    MeResponse update(@AuthenticationPrincipal Jwt jwt, @RequestBody Map<String, Boolean> body) {
        Profile p = profiles.findById(UUID.fromString(jwt.getSubject()))
            .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "다시 로그인해 주세요"));
        if (body.containsKey("history_paused")) p.setHistoryPaused(body.get("history_paused"));
        profiles.save(p);
        return new MeResponse(p.getId(), p.getDisplayName(), p.getEmail(), p.isHistoryPaused());
    }
}
