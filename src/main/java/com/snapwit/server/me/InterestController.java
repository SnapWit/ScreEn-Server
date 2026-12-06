package com.snapwit.server.me;

import com.snapwit.server.common.ApiException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** 관심 분야: 적용 버튼에서 한 번에 교체한다. */
@RestController
@RequestMapping("/api/v1/me/interests")
public class InterestController {
    private final JdbcClient jdbc;

    public InterestController(JdbcClient jdbc) { this.jdbc = jdbc; }

    record Body(List<Integer> categoryIds) {}

    @GetMapping
    List<Integer> get(@AuthenticationPrincipal Jwt jwt) {
        return jdbc.sql("select category_id from user_interests where user_id = :u order by category_id")
            .param("u", UUID.fromString(jwt.getSubject())).query(Integer.class).list();
    }

    @PutMapping
    @Transactional
    List<Integer> replace(@AuthenticationPrincipal Jwt jwt, @RequestBody Body body) {
        UUID uid = UUID.fromString(jwt.getSubject());
        var ids = new LinkedHashSet<>(body.categoryIds() == null ? List.<Integer>of() : body.categoryIds());
        if (!ids.isEmpty()) {
            long known = jdbc.sql("select count(*) from categories where id in (:ids)").param("ids", ids).query(Long.class).single();
            if (known != ids.size()) throw new ApiException(HttpStatus.BAD_REQUEST, "없는 분야가 있어요");
        }
        jdbc.sql("delete from user_interests where user_id = :u").param("u", uid).update();
        for (Integer id : ids) {
            jdbc.sql("insert into user_interests (user_id, category_id) values (:u, :c)").param("u", uid).param("c", id).update();
        }
        return List.copyOf(ids);
    }
}
