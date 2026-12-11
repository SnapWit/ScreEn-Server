package com.snapwit.server.card;

import com.snapwit.server.common.ApiException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * 이미지 깨짐 신고. 신고 한 건으로 이미지를 내리지 않고, 서버가 저장된 주소를 직접 확인한다.
 * 404·410·403이면 깨짐으로 표시하고(앱은 분야 아이콘을 쓴다), 폰 쪽 인터넷 문제(서버 확인은 정상)면 무시한다.
 */
@Service
public class ImageReportService {
    private static final Logger log = LoggerFactory.getLogger(ImageReportService.class);
    static final int RECHECK_MINUTES = 10;

    private final JdbcClient jdbc;
    private final HttpClient http = HttpClient.newBuilder()
        .followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(5)).build();

    private final org.springframework.beans.factory.ObjectProvider<BrokenImageListener> listener;

    public ImageReportService(JdbcClient jdbc, org.springframework.beans.factory.ObjectProvider<BrokenImageListener> listener) {
        this.jdbc = jdbc;
        this.listener = listener;
    }

    static boolean isBrokenStatus(int status) { return status == 404 || status == 410 || status == 403; }

    static String reporterKey(String ip) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest(("snapwit:" + ip).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(h, 0, 12);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    public void report(UUID cardId, String ip) {
        var row = jdbc.sql("""
            select image_url, image_broken,
                   image_checked_at is not null and image_checked_at > now() - make_interval(mins => :m) as recent
            from cards where id = :id""").param("id", cardId).param("m", RECHECK_MINUTES)
            .query((rs, i) -> new Object[]{rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)}).optional()
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다"));
        String url = (String) row[0];
        if (url == null || url.isBlank()) return;
        jdbc.sql("insert into image_reports (card_id, reporter) values (:c, :r) on conflict do nothing")
            .param("c", cardId).param("r", reporterKey(ip)).update();
        if ((boolean) row[1] || (boolean) row[2]) return;
        jdbc.sql("update cards set image_checked_at = now() where id = :id").param("id", cardId).update();
        if (checkBroken(url)) {
            jdbc.sql("update cards set image_broken = true where id = :id").param("id", cardId).update();
            log.warn("이미지 깨짐 표시: card={} url={}", cardId, url);
            var l = listener.getIfAvailable();
            if (l != null) {
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try { l.onCoverImageBroken(cardId); }
                    catch (Exception e) { log.warn("대표 사진 대체 실패: card={}: {}", cardId, e.toString()); }
                });
            }
        }
    }

    boolean checkBroken(String url) {
        try {
            var req = HttpRequest.newBuilder(URI.create(url)).method("HEAD", HttpRequest.BodyPublishers.noBody())
                .timeout(Duration.ofSeconds(8)).header("User-Agent", "SnapWitImageCheck/1.0").build();
            return isBrokenStatus(http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode());
        } catch (Exception e) {
            return false; // 우리 쪽 네트워크 문제일 수 있어 깨짐으로 단정하지 않는다
        }
    }

    /** 본문 이미지(n번) 신고. 대표 이미지와 같은 방식으로 서버가 직접 확인한다. */
    public void reportBody(UUID cardId, int n, String ip) {
        var row = jdbc.sql("""
            select url, broken, checked_at is not null and checked_at > now() - make_interval(mins => :m)
            from card_images where card_id = :id and n = :n""").param("id", cardId).param("n", n).param("m", RECHECK_MINUTES)
            .query((rs, i) -> new Object[]{rs.getString(1), rs.getBoolean(2), rs.getBoolean(3)}).optional()
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "이미지를 찾을 수 없습니다"));
        jdbc.sql("insert into card_image_reports (card_id, n, reporter) values (:c, :n, :r) on conflict do nothing")
            .param("c", cardId).param("n", n).param("r", reporterKey(ip)).update();
        if ((boolean) row[1] || (boolean) row[2]) return;
        jdbc.sql("update card_images set checked_at = now() where card_id = :c and n = :n").param("c", cardId).param("n", n).update();
        if (checkBroken((String) row[0])) {
            jdbc.sql("update card_images set broken = true where card_id = :c and n = :n").param("c", cardId).param("n", n).update();
            log.warn("본문 이미지 깨짐 표시: card={} n={}", cardId, n);
            var l = listener.getIfAvailable();
            if (l != null) {
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try { l.onBodyImageBroken(cardId, n); }
                    catch (Exception e) { log.warn("대체 사진 찾기 실패: card={} n={}: {}", cardId, n, e.toString()); }
                });
            }
        }
    }
}
