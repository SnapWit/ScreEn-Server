package com.snapwit.server.admin;

import com.snapwit.server.ai.CardGenerationService;
import com.snapwit.server.common.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** 운영·생성 쪽 작업. AI가 만든 결과(카드·퀴즈·화제)를 넣고, 도메인 검수와 문의 답변을 한다. */
@RestController
@RequestMapping("/api/v1/admin")
public class AdminController {
    private final JdbcClient jdbc;
    private final AdminCardService cards;
    private final CardGenerationService generation;

    public AdminController(JdbcClient jdbc, AdminCardService cards, CardGenerationService generation) {
        this.jdbc = jdbc;
        this.cards = cards;
        this.generation = generation;
    }

    record GenerateBody(String topic, Integer categoryId) {}

    /** 주제 하나로 AI가 카드 1장 + 퀴즈 2개를 만든다. 위키백과 글을 출처로 쓴다. */
    @PostMapping("/generate/cards")
    @ResponseStatus(HttpStatus.CREATED)
    CardGenerationService.Result generate(@RequestBody GenerateBody b) {
        return generation.generate(b.topic(), b.categoryId());
    }

    record TrendBody(String topic, String reason, UUID cardId, int rank, Instant expiresAt) {}
    record StatusBody(String status) {}
    record ReplyBody(String body) {}
    record Created(UUID id) {}

    private static String need(String v, String label) { return AdminCardService.need(v, label); }

    /** 카드 + 태그 + 출처를 한 번에 저장. 출처 도메인이 허용 목록에 없으면 검수 대기로 새로 만든다. */
    @PostMapping("/cards")
    @ResponseStatus(HttpStatus.CREATED)
    Created createCard(@RequestBody AdminDtos.CardBody b) { return new Created(cards.createCard(b)); }

    /** 카드 내용을 통째로 다시 쓴다(본문·출처 보강용). 이미지는 건드리지 않는다. */
    @PutMapping("/cards/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateCard(@PathVariable UUID id, @RequestBody AdminDtos.CardBody b) { cards.updateCard(id, b); }

    /** 대표 이미지 주소와 작가·라이선스를 넣는다. imageUrl을 비우면 이미지를 뺀다. */
    @PutMapping("/cards/{id}/image")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setImage(@PathVariable UUID id, @RequestBody AdminDtos.ImageBody b) { cards.setImage(id, b); }

    /** 본문 이미지(n번, 1~4)를 넣거나 바꾼다. 본문에는 [[img:N|캡션]] 줄을 따로 써 둔다. */
    @PutMapping("/cards/{id}/images/{n}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setBodyImage(@PathVariable UUID id, @PathVariable int n, @RequestBody AdminDtos.ImageBody b) { cards.setBodyImage(id, n, b); }

    @DeleteMapping("/cards/{id}/images/{n}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteBodyImage(@PathVariable UUID id, @PathVariable int n) { cards.deleteBodyImage(id, n); }

    /** 깨짐으로 표시된 이미지와 신고 수. 교체가 필요한 카드 목록이다. */
    @GetMapping("/image-reports")
    List<Object> imageReports() {
        return jdbc.sql("""
            select c.id, c.title, c.image_url, c.image_broken,
                   (select count(*) from image_reports r where r.card_id = c.id) as reports
            from cards c
            where c.image_broken or exists (select 1 from image_reports r where r.card_id = c.id)
            order by c.image_broken desc, reports desc""")
            .query((rs, i) -> (Object) java.util.Map.of("cardId", rs.getObject(1, UUID.class), "title", rs.getString(2),
                "imageUrl", String.valueOf(rs.getString(3)), "broken", rs.getBoolean(4), "reports", rs.getLong(5))).list();
    }

    /** 내용 신고가 들어온 카드와 사유별 신고 수. 많이 신고된 순이다. */
    @GetMapping("/card-reports")
    List<Object> cardReports() {
        return jdbc.sql("""
            select c.id, c.title, count(*) as total,
                   count(*) filter (where r.reason = 'wrong') as wrong,
                   count(*) filter (where r.reason = 'inappropriate') as inappropriate,
                   count(*) filter (where r.reason = 'other') as other,
                   max(r.created_at) as latest
            from card_reports r join cards c on c.id = r.card_id
            group by c.id, c.title order by total desc, latest desc""")
            .query((rs, i) -> (Object) java.util.Map.of("cardId", rs.getObject(1, UUID.class), "title", rs.getString(2),
                "total", rs.getLong(3), "wrong", rs.getLong(4), "inappropriate", rs.getLong(5), "other", rs.getLong(6),
                "latest", rs.getTimestamp(7).toInstant().toString())).list();
    }

    @PostMapping("/quizzes")
    @ResponseStatus(HttpStatus.CREATED)
    Created createQuiz(@RequestBody AdminDtos.QuizBody b) { return new Created(cards.createQuiz(b)); }

    @PostMapping("/trending-topics")
    @ResponseStatus(HttpStatus.CREATED)
    Created createTrend(@RequestBody TrendBody b) {
        UUID id = UUID.randomUUID();
        Instant exp = b.expiresAt() != null ? b.expiresAt() : Instant.now().plusSeconds(3 * 24 * 3600);
        jdbc.sql("insert into trending_topics (id, topic, reason, card_id, rank, expires_at) values (:id, :t, :r, :c, :k, :x)")
            .param("id", id).param("t", need(b.topic(), "주제")).param("r", b.reason()).param("c", b.cardId())
            .param("k", b.rank()).param("x", java.sql.Timestamp.from(exp)).update();
        return new Created(id);
    }

    /** 도메인 검수: 허용 / 차단 */
    @PatchMapping("/sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void reviewSource(@PathVariable int id, @RequestBody StatusBody b) {
        if (b.status() == null || !Set.of("allowed", "pending", "blocked").contains(b.status()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "status는 allowed, pending, blocked 중 하나예요");
        if (jdbc.sql("update sources set status = :s where id = :id").param("s", b.status()).param("id", id).update() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "출처를 찾을 수 없습니다");
    }

    @GetMapping("/sources")
    List<Object> pendingSources() {
        return jdbc.sql("select id, name, domain, status from sources where status = 'pending' order by id")
            .query((rs, i) -> (Object) java.util.Map.of("id", rs.getInt(1), "name", rs.getString(2),
                "domain", rs.getString(3), "status", rs.getString(4))).list();
    }

    @PostMapping("/inquiries/{id}/replies")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Created reply(@PathVariable UUID id, @RequestBody ReplyBody b) {
        UUID rid = UUID.randomUUID();
        if (jdbc.sql("select count(*) from inquiries where id = :id").param("id", id).query(Integer.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "문의를 찾을 수 없습니다");
        jdbc.sql("insert into inquiry_replies (id, inquiry_id, body) values (:r, :i, :b)")
            .param("r", rid).param("i", id).param("b", need(b.body(), "답변")).update();
        jdbc.sql("update inquiries set status = '답변' where id = :id").param("id", id).update();
        return new Created(rid);
    }
}
