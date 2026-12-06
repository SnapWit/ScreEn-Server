package com.snapwit.server.me;

import com.snapwit.server.common.ApiException;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** 문의·신고. 카드 신고는 type=오류 신고 + cardId. 답변은 운영팀이 넣고 앱은 읽기만 한다. */
@RestController
@RequestMapping("/api/v1")
public class InquiryController {
    private static final Set<String> TYPES = Set.of("오류 신고", "제안", "기타");

    private final JdbcClient jdbc;

    public InquiryController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record CreateBody(String type, String reason, UUID cardId, String body, String replyEmail) {}
    record Item(UUID id, String type, String reason, String status, int replyCount, Instant createdAt) {}
    record Reply(String body, Instant createdAt) {}
    record Detail(UUID id, String type, String reason, UUID cardId, String body, String status,
                  Instant createdAt, List<Reply> replies) {}

    private static UUID uid(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    @PostMapping("/inquiries")
    @ResponseStatus(HttpStatus.CREATED)
    Item create(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateBody req) {
        if (req.type() == null || !TYPES.contains(req.type()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "문의 종류를 골라 주세요");
        if (req.body() == null || req.body().isBlank() || req.body().length() > 2000)
            throw new ApiException(HttpStatus.BAD_REQUEST, "내용은 1~2000자예요");
        if (req.replyEmail() != null && !req.replyEmail().isBlank() && !req.replyEmail().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "이메일 형식이 올바르지 않아요");
        if (req.cardId() != null && jdbc.sql("select count(*) from cards where id = :c").param("c", req.cardId())
            .query(Integer.class).single() == 0) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        UUID id = UUID.randomUUID();
        String email = req.replyEmail() == null || req.replyEmail().isBlank() ? null : req.replyEmail().trim();
        jdbc.sql("""
            insert into inquiries (id, user_id, type, reason, card_id, body, reply_email)
            values (:id, :u, :t, :r, :c, :b, :e)""")
            .param("id", id).param("u", uid(jwt)).param("t", req.type()).param("r", req.reason())
            .param("c", req.cardId()).param("b", req.body().trim()).param("e", email).update();
        return new Item(id, req.type(), req.reason(), "접수", 0, Instant.now());
    }

    @GetMapping("/me/inquiries")
    List<Item> mine(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
            select i.id, i.type, i.reason, i.status, i.created_at,
                   (select count(*) from inquiry_replies r where r.inquiry_id = i.id)
            from inquiries i where i.user_id = :u order by i.created_at desc""").param("u", uid(jwt))
            .query((rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4),
                rs.getInt(6), rs.getTimestamp(5).toInstant())).list();
    }

    @GetMapping("/me/inquiries/{id}")
    Detail detail(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        Detail d = jdbc.sql("""
            select id, type, reason, card_id, body, status, created_at from inquiries where id = :id and user_id = :u""")
            .param("id", id).param("u", uid(jwt))
            .query((rs, n) -> new Detail(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), rs.getTimestamp(7).toInstant(), List.of()))
            .optional().orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "문의를 찾을 수 없습니다"));
        List<Reply> replies = jdbc.sql("select body, created_at from inquiry_replies where inquiry_id = :id order by created_at")
            .param("id", id).query((rs, n) -> new Reply(rs.getString(1), rs.getTimestamp(2).toInstant())).list();
        return new Detail(d.id(), d.type(), d.reason(), d.cardId(), d.body(), d.status(), d.createdAt(), replies);
    }
}
