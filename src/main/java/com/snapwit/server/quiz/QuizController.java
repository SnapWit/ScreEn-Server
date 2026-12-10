package com.snapwit.server.quiz;

import com.snapwit.server.quiz.QuizService.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class QuizController {
    private final QuizService service;

    public QuizController(QuizService service) { this.service = service; }

    private static UUID uid(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    record AttemptRequest(String answer) {}

    @GetMapping("/quiz/today")
    Today today(@AuthenticationPrincipal Jwt jwt) { return service.today(jwt == null ? null : uid(jwt)); }

    @PostMapping("/quiz/{id}/attempt")
    AttemptResult attempt(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody AttemptRequest req) {
        return service.attempt(uid(jwt), id, req.answer());
    }

    /** 게스트도 채점만 받을 수 있다. 기록과 일일 횟수는 로그인 사용자의 attempt에서만 쌓는다. */
    @PostMapping("/quiz/{id}/check")
    CheckResult check(@PathVariable UUID id, @RequestBody AttemptRequest req) {
        return service.check(id, req.answer());
    }

    @PostMapping("/quiz/reward")
    Today reward(@AuthenticationPrincipal Jwt jwt) { return service.claimReward(uid(jwt)); }

    @GetMapping("/me/attempts")
    List<AttemptItem> attempts(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) Boolean correct,
                               @RequestParam(defaultValue = "50") int limit) {
        return service.attempts(uid(jwt), correct, limit);
    }

    @DeleteMapping("/me/attempts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOne(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) { service.deleteAttempt(uid(jwt), id); }

    @DeleteMapping("/me/attempts")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAll(@AuthenticationPrincipal Jwt jwt) { service.deleteAllAttempts(uid(jwt)); }
}
