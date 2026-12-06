package com.snapwit.server.me;

import com.snapwit.server.common.ApiException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

/** 북마크 그룹. "좋아요" 고정 그룹은 행이 없고 앱이 맨 앞에 붙인다(GET /me/likes). */
@RestController
@RequestMapping("/api/v1/me")
public class GroupController {
    private final JdbcClient jdbc;

    public GroupController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record Group(UUID id, String name, int cardCount) {}
    record Contained(UUID groupId, String name, boolean contained) {}
    record GroupCard(UUID id, String title, int likeCount) {}
    record NameBody(String name) {}

    private static UUID uid(Jwt jwt) { return UUID.fromString(jwt.getSubject()); }

    private static String cleanName(String name) {
        String n = name == null ? "" : name.trim();
        if (n.isEmpty() || n.length() > 30) throw new ApiException(HttpStatus.BAD_REQUEST, "그룹 이름은 1~30자예요");
        return n;
    }

    private void owned(UUID gid, UUID uid) {
        if (jdbc.sql("select count(*) from card_groups where id = :g and user_id = :u").param("g", gid).param("u", uid)
            .query(Integer.class).single() == 0) throw new ApiException(HttpStatus.NOT_FOUND, "그룹을 찾을 수 없습니다");
    }

    @GetMapping("/groups")
    List<Group> list(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("""
            select g.id, g.name, count(gc.card_id) from card_groups g left join group_cards gc on gc.group_id = g.id
            where g.user_id = :u group by g.id order by g.created_at""").param("u", uid(jwt))
            .query((rs, i) -> new Group(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3))).list();
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.CREATED)
    Group create(@AuthenticationPrincipal Jwt jwt, @RequestBody NameBody body) {
        UUID id = UUID.randomUUID();
        String name = cleanName(body.name());
        jdbc.sql("insert into card_groups (id, user_id, name) values (:id, :u, :n)").param("id", id).param("u", uid(jwt)).param("n", name).update();
        return new Group(id, name, 0);
    }

    @PatchMapping("/groups/{gid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void rename(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID gid, @RequestBody NameBody body) {
        owned(gid, uid(jwt));
        jdbc.sql("update card_groups set name = :n where id = :g").param("n", cleanName(body.name())).param("g", gid).update();
    }

    /** 그룹만 지우고 카드는 그대로 둔다. */
    @DeleteMapping("/groups/{gid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID gid) {
        jdbc.sql("delete from card_groups where id = :g and user_id = :u").param("g", gid).param("u", uid(jwt)).update();
    }

    @GetMapping("/groups/{gid}/cards")
    List<GroupCard> cards(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID gid) {
        owned(gid, uid(jwt));
        return jdbc.sql("""
            select c.id, c.title, c.like_count from group_cards gc join cards c on c.id = gc.card_id
            where gc.group_id = :g order by gc.created_at desc""").param("g", gid)
            .query((rs, i) -> new GroupCard(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(3))).list();
    }

    @PutMapping("/groups/{gid}/cards/{cid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void add(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID gid, @PathVariable UUID cid) {
        owned(gid, uid(jwt));
        if (jdbc.sql("select count(*) from cards where id = :c").param("c", cid).query(Integer.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("insert into group_cards (group_id, card_id) values (:g, :c) on conflict do nothing").param("g", gid).param("c", cid).update();
    }

    @DeleteMapping("/groups/{gid}/cards/{cid}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID gid, @PathVariable UUID cid) {
        owned(gid, uid(jwt));
        jdbc.sql("delete from group_cards where group_id = :g and card_id = :c").param("g", gid).param("c", cid).update();
    }

    /** 북마크 시트: 이 카드가 내 그룹 중 어디에 담겨 있는지 */
    @GetMapping("/cards/{cid}/groups")
    List<Contained> containing(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID cid) {
        return jdbc.sql("""
            select g.id, g.name, exists (select 1 from group_cards gc where gc.group_id = g.id and gc.card_id = :c)
            from card_groups g where g.user_id = :u order by g.created_at""").param("c", cid).param("u", uid(jwt))
            .query((rs, i) -> new Contained(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3))).list();
    }
}
