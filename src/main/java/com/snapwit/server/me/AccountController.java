package com.snapwit.server.me;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 탈퇴(Play 정책: 사용자 데이터 전체 삭제).
 * profiles를 지우면 관심·좋아요·그룹·기록·푼 문제·출처 설정이 CASCADE로 함께 지워진다.
 * 문의는 남기되(결정) user_id는 FK(SET NULL)로 비워지고, 답장 이메일은 여기서 먼저 지워 익명으로 보관한다.
 */
@RestController
@RequestMapping("/api/v1/me")
public class AccountController {
    private final JdbcClient jdbc;

    public AccountController(JdbcClient jdbc) { this.jdbc = jdbc; }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@AuthenticationPrincipal Jwt jwt) {
        UUID uid = UUID.fromString(jwt.getSubject());
        jdbc.sql("update inquiries set reply_email = null where user_id = :u").param("u", uid).update();
        jdbc.sql("delete from profiles where id = :u").param("u", uid).update();
    }
}
