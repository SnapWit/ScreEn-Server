package com.snapwit.server.admin;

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

    public AdminController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record SourceRef(String domain, String url, String title) {}
    record CardBody(Integer categoryId, String title, List<String> summary, String shortBody, String point,
                    String body, List<String> tags, List<SourceRef> sources) {}
    record QuizBody(UUID cardId, String type, String question, String shortTitle, Boolean answerOx,
                    List<String> answers, String hint, String explanation) {}
    record TrendBody(String topic, String reason, UUID cardId, int rank, Instant expiresAt) {}
    record StatusBody(String status) {}
    record ReplyBody(String body) {}
    record Created(UUID id) {}

    private static String need(String v, String label) {
        if (v == null || v.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, label + "이(가) 필요합니다");
        return v.trim();
    }

    /** 카드 + 태그 + 출처를 한 번에 저장. 출처 도메인이 허용 목록에 없으면 검수 대기로 새로 만든다. */
    @PostMapping("/cards")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Created createCard(@RequestBody CardBody b) {
        if (b.summary() == null || b.summary().size() != 3) throw new ApiException(HttpStatus.BAD_REQUEST, "요약은 3줄이어야 해요");
        if (b.sources() == null || b.sources().isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "출처가 하나 이상 필요해요");
        UUID id = UUID.randomUUID();
        jdbc.sql("""
            insert into cards (id, category_id, title, summary_1, summary_2, summary_3, short_body, point, body)
            values (:id, :cat, :t, :s1, :s2, :s3, :sb, :p, :body)""")
            .param("id", id).param("cat", b.categoryId()).param("t", need(b.title(), "제목"))
            .param("s1", b.summary().get(0)).param("s2", b.summary().get(1)).param("s3", b.summary().get(2))
            .param("sb", need(b.shortBody(), "짧은 본문")).param("p", need(b.point(), "포인트"))
            .param("body", need(b.body(), "상세 본문")).update();
        if (b.tags() != null) for (String tag : b.tags().stream().map(String::trim).filter(s -> !s.isEmpty()).distinct().toList()) {
            jdbc.sql("insert into tags (name) values (:n) on conflict (name) do nothing").param("n", tag).update();
            jdbc.sql("insert into card_tags (card_id, tag_id) select :c, id from tags where name = :n on conflict do nothing")
                .param("c", id).param("n", tag).update();
        }
        for (SourceRef s : b.sources()) {
            String domain = need(s.domain(), "출처 도메인").toLowerCase();
            jdbc.sql("insert into sources (name, domain, status) values (:d, :d, 'pending') on conflict (domain) do nothing")
                .param("d", domain).update();
            jdbc.sql("""
                insert into card_sources (card_id, source_id, url, title)
                select :c, id, :u, :t from sources where domain = :d on conflict (card_id, source_id) do nothing""")
                .param("c", id).param("u", need(s.url(), "출처 주소")).param("t", s.title()).param("d", domain).update();
        }
        return new Created(id);
    }

    @PostMapping("/quizzes")
    @ResponseStatus(HttpStatus.CREATED)
    Created createQuiz(@RequestBody QuizBody b) {
        boolean ox = "ox".equals(b.type());
        if (!ox && !"short".equals(b.type())) throw new ApiException(HttpStatus.BAD_REQUEST, "type은 ox 또는 short예요");
        if (ox && b.answerOx() == null) throw new ApiException(HttpStatus.BAD_REQUEST, "O/X 정답이 필요해요");
        if (!ox && (b.answers() == null || b.answers().isEmpty())) throw new ApiException(HttpStatus.BAD_REQUEST, "정답이 필요해요");
        UUID id = UUID.randomUUID();
        jdbc.sql("""
            insert into quizzes (id, card_id, type, question, short_title, answer_ox, answers, hint, explanation)
            values (:id, :c, :t, :q, :st, :ox, :ans, :h, :e)""")
            .param("id", id).param("c", b.cardId()).param("t", b.type()).param("q", need(b.question(), "문제"))
            .param("st", need(b.shortTitle(), "짧은 제목")).param("ox", ox ? b.answerOx() : null)
            .param("ans", ox ? null : b.answers().toArray(new String[0])).param("h", b.hint())
            .param("e", need(b.explanation(), "해설")).update();
        return new Created(id);
    }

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
