package com.snapwit.server.admin;

import com.snapwit.server.admin.AdminDtos.*;
import com.snapwit.server.common.ApiException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 카드·퀴즈 저장. 관리자 API와 AI 카드 생성이 같이 쓴다. */
@Service
public class AdminCardService {
    private final JdbcClient jdbc;

    public AdminCardService(JdbcClient jdbc) { this.jdbc = jdbc; }

    static String need(String v, String label) {
        if (v == null || v.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, label + "이(가) 필요합니다");
        return v.trim();
    }

    @Transactional
    public UUID createCard(CardBody b) {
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
        saveTagsAndSources(id, b);
        return id;
    }

    private void saveTagsAndSources(UUID id, CardBody b) {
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
    }

    /** 카드 내용을 통째로 바꾼다(제목·요약·본문·태그·출처). 이미지와 좋아요·조회수는 그대로 둔다. */
    @Transactional
    public void updateCard(UUID id, CardBody b) {
        if (b.summary() == null || b.summary().size() != 3) throw new ApiException(HttpStatus.BAD_REQUEST, "요약은 3줄이어야 해요");
        if (b.sources() == null || b.sources().isEmpty()) throw new ApiException(HttpStatus.BAD_REQUEST, "출처가 하나 이상 필요해요");
        int n = jdbc.sql("""
            update cards set category_id = :cat, title = :t, summary_1 = :s1, summary_2 = :s2, summary_3 = :s3,
              short_body = :sb, point = :p, body = :body where id = :id""")
            .param("id", id).param("cat", b.categoryId()).param("t", need(b.title(), "제목"))
            .param("s1", b.summary().get(0)).param("s2", b.summary().get(1)).param("s3", b.summary().get(2))
            .param("sb", need(b.shortBody(), "짧은 본문")).param("p", need(b.point(), "포인트"))
            .param("body", need(b.body(), "상세 본문")).update();
        if (n == 0) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("delete from card_tags where card_id = :id").param("id", id).update();
        jdbc.sql("delete from card_sources where card_id = :id").param("id", id).update();
        saveTagsAndSources(id, b);
    }

    /** 이미지를 바꾼다. 새 이미지를 넣으면 깨짐 표시와 신고 기록을 지운다. imageUrl이 비어 있으면 이미지를 뺀다. */
    @Transactional
    public void setImage(UUID id, ImageBody b) {
        String url = b.imageUrl() == null || b.imageUrl().isBlank() ? null : b.imageUrl().trim();
        if (url != null && !url.startsWith("https://")) throw new ApiException(HttpStatus.BAD_REQUEST, "이미지 주소는 https여야 해요");
        if (url != null && (b.author() == null || b.author().isBlank() || b.license() == null || b.license().isBlank()))
            throw new ApiException(HttpStatus.BAD_REQUEST, "작가와 라이선스가 필요해요");
        int n = jdbc.sql("""
            update cards set image_url = :u, image_author = :a, image_license = :l, image_source_url = :s,
              image_broken = false, image_checked_at = null where id = :id""")
            .param("id", id).param("u", url).param("a", url == null ? null : b.author())
            .param("l", url == null ? null : b.license()).param("s", url == null ? null : b.sourceUrl()).update();
        if (n == 0) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("delete from image_reports where card_id = :id").param("id", id).update();
    }

    static final java.util.Set<String> IMAGE_HOSTS = java.util.Set.of("upload.wikimedia.org");

    /** 본문 이미지(n번)를 넣거나 바꾼다. 허용된 도메인의 https 주소와 작가, 라이선스가 있어야 한다. */
    @Transactional
    public void setBodyImage(UUID id, int n, ImageBody b) {
        if (n < 1 || n > 4) throw new ApiException(HttpStatus.BAD_REQUEST, "이미지 번호는 1~4예요");
        String url = b.imageUrl() == null ? "" : b.imageUrl().trim();
        String host;
        try { host = java.net.URI.create(url).getHost(); } catch (IllegalArgumentException e) { host = null; }
        if (!url.startsWith("https://") || host == null || !IMAGE_HOSTS.contains(host))
            throw new ApiException(HttpStatus.BAD_REQUEST, "허용된 도메인의 https 주소가 필요해요: " + IMAGE_HOSTS);
        if (b.author() == null || b.author().isBlank() || b.license() == null || b.license().isBlank())
            throw new ApiException(HttpStatus.BAD_REQUEST, "작가와 라이선스가 필요해요");
        if (jdbc.sql("select count(*) from cards where id = :id").param("id", id).query(Integer.class).single() == 0)
            throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        jdbc.sql("""
            insert into card_images (card_id, n, url, author, license, source_url) values (:id, :n, :u, :a, :l, :s)
            on conflict (card_id, n) do update set url = :u, author = :a, license = :l, source_url = :s,
              broken = false, checked_at = null""")
            .param("id", id).param("n", n).param("u", url).param("a", b.author().trim()).param("l", b.license().trim())
            .param("s", b.sourceUrl()).update();
        jdbc.sql("delete from card_image_reports where card_id = :id and n = :n").param("id", id).param("n", n).update();
    }

    @Transactional
    public void deleteBodyImage(UUID id, int n) {
        jdbc.sql("delete from card_images where card_id = :id and n = :n").param("id", id).param("n", n).update();
    }

    @Transactional
    public UUID createQuiz(QuizBody b) {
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
        return id;
    }
}
