package com.snapwit.server.card;

import com.snapwit.server.common.ApiException;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** 카드 내용 신고. 로그인 없이 받고, 같은 사람(IP 해시)이 같은 카드를 다시 신고하면 사유만 바꾼다. */
@Service
public class CardReportService {
    static final Set<String> REASONS = Set.of("wrong", "inappropriate", "other");
    static final int MAX_NOTE = 500;

    private final JdbcClient jdbc;

    public CardReportService(JdbcClient jdbc) { this.jdbc = jdbc; }

    public void report(UUID cardId, String reason, String note, String ip) {
        if (reason == null || !REASONS.contains(reason))
            throw new ApiException(HttpStatus.BAD_REQUEST, "reason은 wrong, inappropriate, other 중 하나예요");
        String n = note == null || note.isBlank() ? null : note.trim();
        if (n != null && n.length() > MAX_NOTE) n = n.substring(0, MAX_NOTE);
        if (jdbc.sql("select count(*) from cards where id = :id").param("id", cardId).query(Integer.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("""
            insert into card_reports (card_id, reporter, reason, note) values (:c, :r, :why, :n)
            on conflict (card_id, reporter) do update set reason = :why, note = :n, created_at = now()""")
            .param("c", cardId).param("r", ImageReportService.reporterKey(ip)).param("why", reason).param("n", n).update();
    }
}
