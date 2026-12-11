package com.snapwit.server.card;

import com.snapwit.server.card.CardDtos.*;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class CardController {
    private final CardService service;
    private final CategoryRepository categories;
    private final ImageReportService imageReports;
    private final CardReportService cardReports;

    public CardController(CardService service, CategoryRepository categories, ImageReportService imageReports,
                          CardReportService cardReports) {
        this.imageReports = imageReports;
        this.cardReports = cardReports;
        this.service = service;
        this.categories = categories;
    }

    record CategoryResponse(Integer id, String name) {}

    @GetMapping("/categories")
    List<CategoryResponse> categories() {
        return categories.findAll().stream().map(c -> new CategoryResponse(c.getId(), c.getName())).toList();
    }

    /** GET /cards?categories=1,2&cursor=&limit= : 숏츠 피드 / 홈 새로 올라온 / 관심 분야 카드 */
    @GetMapping("/cards")
    CardPage feed(@RequestParam(required = false) List<Integer> categories,
                  @RequestParam(required = false) String cursor,
                  @RequestParam(defaultValue = "20") int limit) {
        return service.feed(categories, cursor, limit);
    }

    @GetMapping("/cards/recommended")
    ResponseEntity<CardSummary> recommended(@RequestParam(required = false) List<Integer> categories) {
        CardSummary c = service.recommended(categories);
        return c == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(c);
    }

    @GetMapping("/cards/trending")
    List<CardSummary> trending(@RequestParam(defaultValue = "10") int limit) { return service.trending(limit); }

    @GetMapping("/cards/top-liked")
    List<CardSummary> topLiked(@RequestParam(defaultValue = "week") String period,
                               @RequestParam(defaultValue = "10") int limit) {
        return service.topLiked(period, limit);
    }

    @GetMapping("/cards/search")
    List<CardSummary> search(@RequestParam String q, @RequestParam(defaultValue = "20") int limit) {
        return service.search(q, limit);
    }

    @GetMapping("/cards/{id}/related")
    List<CardSummary> related(@PathVariable UUID id, @RequestParam(defaultValue = "10") int limit) {
        return service.related(id, limit);
    }

    @GetMapping("/cards/{id}")
    CardDetail detail(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.detail(id, jwt == null ? null : UUID.fromString(jwt.getSubject()));
    }

    /** 앱이 이미지를 못 불러왔을 때 알린다. 서버가 주소를 직접 확인해서 정말 깨졌을 때만 깨짐으로 표시한다. */
    @PostMapping("/cards/{id}/image-report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reportImage(@PathVariable UUID id, jakarta.servlet.http.HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        String ip = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        imageReports.report(id, ip);
    }

    /** 본문 이미지(n번)를 못 불러왔을 때 알린다. */
    @PostMapping("/cards/{id}/images/{n}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reportBodyImage(@PathVariable UUID id, @PathVariable int n, jakarta.servlet.http.HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        String ip = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        imageReports.reportBody(id, n, ip);
    }

    record CardReportBody(String reason, String note) {}

    /** 카드 내용 신고: reason은 wrong(틀린 정보), inappropriate(부적절함), other. 로그인 없이 가능. */
    @PostMapping("/cards/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reportCard(@PathVariable UUID id, @RequestBody CardReportBody b, jakarta.servlet.http.HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        String ip = fwd != null && !fwd.isBlank() ? fwd.split(",")[0].trim() : req.getRemoteAddr();
        cardReports.report(id, b.reason(), b.note(), ip);
    }

    @PostMapping("/cards/{id}/view")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void view(@PathVariable UUID id) { service.view(id); }

    @PutMapping("/cards/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void like(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.like(UUID.fromString(jwt.getSubject()), id);
    }

    @DeleteMapping("/cards/{id}/like")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unlike(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        service.unlike(UUID.fromString(jwt.getSubject()), id);
    }

    @GetMapping("/me/likes")
    List<CardSummary> myLikes(@AuthenticationPrincipal Jwt jwt) {
        return service.liked(UUID.fromString(jwt.getSubject()));
    }
}
