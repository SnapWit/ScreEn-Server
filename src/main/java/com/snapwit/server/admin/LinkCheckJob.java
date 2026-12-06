package com.snapwit.server.admin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 출처 링크 점검: AI 없이 응답 코드만 본다.
 * 200대 ok, 301/308 moved(새 주소 반영), 404/410 실패, 5xx·시간 초과는 일시적일 수 있어 실패로만 센다.
 * 연속 3번 실패하면 broken. 오래 확인 안 한 순서로 한 번에 일부만 돌려서 도메인에 부담을 줄인다.
 */
@Component
public class LinkCheckJob {
    private static final Logger log = LoggerFactory.getLogger(LinkCheckJob.class);
    static final int BROKEN_AFTER = 3;
    static final int BATCH = 50;
    static final int RECHECK_DAYS = 30; // 제안: 한 달에 한 번

    private final JdbcClient jdbc;
    private final AdminProperties props;
    private final HttpClient http = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NEVER).connectTimeout(Duration.ofSeconds(8)).build();

    public LinkCheckJob(JdbcClient jdbc, AdminProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    record Row(UUID cardId, int sourceId, String url, int failCount) {}

    /** 매일 새벽 4시(한국 시간)에 한 묶음씩 */
    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Seoul")
    public void scheduled() {
        if (props.linkCheckEnabled()) runBatch();
    }

    public int runBatch() {
        List<Row> rows = jdbc.sql("""
            select card_id, source_id, url, fail_count from card_sources
            where last_checked_at is null or last_checked_at < now() - make_interval(days => :d)
            order by last_checked_at nulls first limit :n""").param("d", RECHECK_DAYS).param("n", BATCH)
            .query((rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getInt(4))).list();
        for (Row r : rows) check(r);
        log.info("링크 점검 {}건", rows.size());
        return rows.size();
    }

    void check(Row r) {
        try {
            var req = HttpRequest.newBuilder(URI.create(r.url())).method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(10)).header("User-Agent", "SnapWitLinkCheck/1.0").build();
            HttpResponse<Void> res = http.send(req, HttpResponse.BodyHandlers.discarding());
            int code = res.statusCode();
            if (code / 100 == 2) {
                update(r, "ok", 0, null);
            } else if (code == 301 || code == 308) {
                String loc = res.headers().firstValue("Location").map(l -> URI.create(r.url()).resolve(l).toString()).orElse(null);
                update(r, "moved", 0, loc);
            } else {
                fail(r);
            }
        } catch (Exception e) {
            fail(r);
        }
    }

    private void fail(Row r) {
        int fails = r.failCount() + 1;
        update(r, fails >= BROKEN_AFTER ? "broken" : "unknown", fails, null);
    }

    private void update(Row r, String status, int fails, String newUrl) {
        jdbc.sql("""
            update card_sources set link_status = :s, fail_count = :f, last_checked_at = now(), url = coalesce(:u, url)
            where card_id = :c and source_id = :src""")
            .param("s", status).param("f", fails).param("u", newUrl).param("c", r.cardId()).param("src", r.sourceId()).update();
    }
}
