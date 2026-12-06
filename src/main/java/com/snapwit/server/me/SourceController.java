package com.snapwit.server.me;

import com.snapwit.server.common.ApiException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** 출처 목록(게스트 가능)과 내 출처 설정(필수·권유), 도메인 직접 추가(검수 대기). */
@RestController
@RequestMapping("/api/v1")
public class SourceController {
    private static final Set<String> LEVELS = Set.of("required", "preferred");

    private final JdbcClient jdbc;

    public SourceController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record Source(int id, String name, String domain, String tier) {}
    record Pref(int sourceId, String name, String domain, String level) {}
    record LevelBody(String level) {}
    record DomainBody(String domain) {}

    @GetMapping("/sources")
    List<Source> sources() {
        return jdbc.sql("select id, name, domain, tier from sources where status = 'allowed' order by id")
            .query((rs, i) -> new Source(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
    }

    @GetMapping("/me/source-prefs")
    List<Pref> prefs(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
            select s.id, s.name, s.domain, p.level from user_source_prefs p join sources s on s.id = p.source_id
            where p.user_id = :u order by s.id""").param("u", UUID.fromString(jwt.getSubject()))
            .query((rs, i) -> new Pref(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4))).list();
    }

    @PutMapping("/me/source-prefs/{sourceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void put(@AuthenticationPrincipal Jwt jwt, @PathVariable int sourceId, @RequestBody LevelBody body) {
        if (body.level() == null || !LEVELS.contains(body.level()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "level은 required 또는 preferred예요");
        int exists = jdbc.sql("select count(*) from sources where id = :id and status = 'allowed'")
            .param("id", sourceId).query(Integer.class).single();
        if (exists == 0) throw new ApiException(HttpStatus.NOT_FOUND, "출처를 찾을 수 없습니다");
        jdbc.sql("""
            insert into user_source_prefs (user_id, source_id, level) values (:u, :s, :l)
            on conflict (user_id, source_id) do update set level = excluded.level""")
            .param("u", UUID.fromString(jwt.getSubject())).param("s", sourceId).param("l", body.level()).update();
    }

    @DeleteMapping("/me/source-prefs/{sourceId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable int sourceId) {
        jdbc.sql("delete from user_source_prefs where user_id = :u and source_id = :s")
            .param("u", UUID.fromString(jwt.getSubject())).param("s", sourceId).update();
    }

    /** 도메인만 받아 검수 대기로 저장. 승인되면 /sources 에 나타난다. */
    @PostMapping("/sources/request")
    @ResponseStatus(HttpStatus.ACCEPTED)
    void request(@RequestBody DomainBody body) {
        String d = body.domain() == null ? "" : body.domain().trim().toLowerCase()
            .replaceFirst("^https?://", "").replaceFirst("^www\\.", "").replaceFirst("/.*$", "");
        if (!d.matches("[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)+"))
            throw new ApiException(HttpStatus.BAD_REQUEST, "도메인 형식이 올바르지 않아요");
        jdbc.sql("insert into sources (name, domain, status) values (:d, :d, 'pending') on conflict (domain) do nothing")
            .param("d", d).update();
    }
}
