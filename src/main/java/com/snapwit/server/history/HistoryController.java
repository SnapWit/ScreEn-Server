package com.snapwit.server.history;

import com.snapwit.server.common.ApiException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** 내가 본 정보. 90일, 500개까지만 보관(제안값). 일시정지 중이면 저장하지 않는다. */
@RestController
@RequestMapping("/api/v1/me/history")
public class HistoryController {
    static final int KEEP_DAYS = 90;
    static final int KEEP_COUNT = 500;

    private final JdbcClient jdbc;

    public HistoryController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record AddRequest(UUID cardId) {}
    record Item(UUID id, UUID cardId, String title, Instant viewedAt) {}
    record Page(List<Item> items, String nextCursor) {}

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void add(@AuthenticationPrincipal Jwt jwt, @RequestBody AddRequest req) {
        UUID uid = UUID.fromString(jwt.getSubject());
        if (req.cardId() == null) throw new ApiException(HttpStatus.BAD_REQUEST, "card_id가 필요합니다");
        boolean paused = jdbc.sql("select history_paused from profiles where id = :u")
            .param("u", uid).query(Boolean.class).optional().orElse(false);
        if (paused) return;
        if (jdbc.sql("select count(*) from cards where id = :c").param("c", req.cardId()).query(Long.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("insert into view_history (id, user_id, card_id) values (:id, :u, :c)")
            .param("id", UUID.randomUUID()).param("u", uid).param("c", req.cardId()).update();
        jdbc.sql("delete from view_history where user_id = :u and viewed_at < now() - make_interval(days => :d)")
            .param("u", uid).param("d", KEEP_DAYS).update();
        jdbc.sql("""
            delete from view_history where id in (
              select id from view_history where user_id = :u order by viewed_at desc offset :n)""")
            .param("u", uid).param("n", KEEP_COUNT).update();
    }

    @GetMapping
    Page list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String cursor,
              @RequestParam(defaultValue = "30") int limit) {
        int n = Math.min(Math.max(limit, 1), 100);
        OffsetDateTime before = cursor == null || cursor.isBlank() ? null : OffsetDateTime.parse(cursor);
        List<Item> items = jdbc.sql("""
            select h.id, h.card_id, c.title, h.viewed_at from view_history h join cards c on c.id = h.card_id
            where h.user_id = :u and (cast(:b as timestamptz) is null or h.viewed_at < :b)
            order by h.viewed_at desc limit :n""")
            .param("u", UUID.fromString(jwt.getSubject())).param("b", before).param("n", n)
            .query((rs, i) -> new Item(rs.getObject("id", UUID.class), rs.getObject("card_id", UUID.class),
                rs.getString("title"), rs.getTimestamp("viewed_at").toInstant()))
            .list();
        String next = items.size() == n ? items.get(items.size() - 1).viewedAt().toString() : null;
        return new Page(items, next);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteOne(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        jdbc.sql("delete from view_history where id = :id and user_id = :u")
            .param("id", id).param("u", UUID.fromString(jwt.getSubject())).update();
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteAll(@AuthenticationPrincipal Jwt jwt) {
        jdbc.sql("delete from view_history where user_id = :u").param("u", UUID.fromString(jwt.getSubject())).update();
    }
}
