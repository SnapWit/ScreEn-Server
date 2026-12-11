package com.snapwit.server.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snapwit.server.admin.AdminCardService;
import com.snapwit.server.admin.AdminDtos.ImageBody;
import com.snapwit.server.card.BrokenImageListener;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * 본문 사진이 깨졌을 때 같은 주제의 다른 후보를 찾아, AI가 그 자리 글에 어울리는지 보고 고른다.
 * 어울리는 게 없으면 아무것도 하지 않는다(깨진 사진은 이미 응답에서 빠진다).
 */
@Service
public class ImageReplaceService implements BrokenImageListener {
    private static final Logger log = LoggerFactory.getLogger(ImageReplaceService.class);

    private final JdbcClient jdbc;
    private final ImageSource images;
    private final TextGenerator ai;
    private final AdminCardService store;
    private final ObjectMapper mapper;

    public ImageReplaceService(JdbcClient jdbc, ImageSource images, TextGenerator ai, AdminCardService store, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.images = images;
        this.ai = ai;
        this.store = store;
        this.mapper = mapper;
    }

    @Override
    public void onBodyImageBroken(UUID cardId, int n) {
        var card = jdbc.sql("select title, body from cards where id = :id").param("id", cardId)
            .query((rs, i) -> new String[]{rs.getString(1), rs.getString(2)}).optional().orElse(null);
        if (card == null) return;
        Set<String> used = Set.copyOf(jdbc.sql("select url from card_images where card_id = :id").param("id", cardId)
            .query(String.class).list());
        List<ImageSource.Candidate> cands = new ArrayList<>();
        for (var c : images.find(card[0])) if (!used.contains(c.url())) cands.add(c);
        if (cands.isEmpty()) { log.info("대체 후보 없음: card={} n={}", cardId, n); return; }
        String context = context(card[1], n);
        if (context == null) return;
        Pick pick = parsePick(ai.generateJson(prompt(card[0], context, cands)), cands.size());
        if (pick == null) { log.info("AI가 어울리는 대체 사진 없음: card={} n={}", cardId, n); return; }
        var c = cands.get(pick.index);
        store.setBodyImage(cardId, n, new ImageBody(c.url(), c.author(), c.license(), c.sourceUrl()));
        jdbc.sql("update cards set body = :b where id = :id").param("id", cardId)
            .param("b", withCaption(card[1], n, pick.caption)).update();
        log.info("본문 사진 교체: card={} n={}", cardId, n);
    }

    @Override
    public void onCoverImageBroken(UUID cardId) {
        var card = jdbc.sql("select title, summary_1, summary_2, summary_3 from cards where id = :id").param("id", cardId)
            .query((rs, i) -> new String[]{rs.getString(1), rs.getString(2) + " " + rs.getString(3) + " " + rs.getString(4)})
            .optional().orElse(null);
        if (card == null) return;
        Set<String> used = new java.util.HashSet<>(jdbc.sql("select url from card_images where card_id = :id")
            .param("id", cardId).query(String.class).list());
        jdbc.sql("select image_url from cards where id = :id").param("id", cardId).query(String.class).optional()
            .ifPresent(used::add);
        List<ImageSource.Candidate> cands = new ArrayList<>();
        for (var c : images.find(card[0])) if (!used.contains(c.url())) cands.add(c);
        if (cands.isEmpty()) { log.info("대표 사진 대체 후보 없음: card={}", cardId); return; }
        Pick pick = parsePick(ai.generateJson(coverPrompt(card[0], card[1], cands)), cands.size());
        if (pick == null) { log.info("AI가 어울리는 대표 사진 없음: card={}", cardId); return; }
        var c = cands.get(pick.index);
        store.setImage(cardId, new ImageBody(c.url(), c.author(), c.license(), c.sourceUrl()));
        log.info("대표 사진 교체: card={}", cardId);
    }

    static String coverPrompt(String title, String summary, List<ImageSource.Candidate> cands) {
        StringBuilder sb = new StringBuilder();
        sb.append("카드 '").append(title).append("'의 대표 사진이 깨져서 대신 쓸 사진을 골라야 해.\n카드 요약: ")
          .append(summary).append("\n\n후보 사진:\n");
        for (int i = 0; i < cands.size(); i++) sb.append(i + 1).append(") ").append(cands.get(i).description()).append('\n');
        sb.append("\n주제를 한눈에 보여 주는 후보가 있으면 번호를, 없으면 0을 pick에 넣어. caption은 사진 설명을 짧게 옮겨 써(대표 사진에는 쓰이지 않아).\n")
          .append("JSON만 출력: {\"pick\":0,\"caption\":\"\"}");
        return sb.toString();
    }

    private static final Pattern LINE = Pattern.compile("^\\s*\\[\\[img:(\\d+)(?:\\|[^\\]]*)?\\]\\]\\s*$");

    /** n번 사진 줄 앞뒤의 글(앞 2문단, 뒤 1문단). 줄이 없으면 null. */
    static String context(String body, int n) {
        String[] lines = body.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            var m = LINE.matcher(lines[i]);
            if (m.matches() && Integer.parseInt(m.group(1)) == n) {
                List<String> before = new ArrayList<>(), after = new ArrayList<>();
                for (int j = i - 1; j >= 0 && before.size() < 2; j--) if (!lines[j].isBlank() && !LINE.matcher(lines[j]).matches()) before.add(0, lines[j]);
                for (int j = i + 1; j < lines.length && after.isEmpty(); j++) if (!lines[j].isBlank() && !LINE.matcher(lines[j]).matches()) after.add(lines[j]);
                return String.join("\n", before) + "\n[사진 자리]\n" + String.join("\n", after);
            }
        }
        return null;
    }

    static String withCaption(String body, int n, String caption) {
        String clean = caption.replaceAll("[\\[\\]|\\n\\r]", " ").trim();
        StringBuilder out = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            var m = LINE.matcher(line);
            if (m.matches() && Integer.parseInt(m.group(1)) == n) line = "[[img:" + n + "|" + clean + "]]";
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString();
    }

    record Pick(int index, String caption) {}

    /** AI 답을 믿지 않고 번호 범위와 캡션을 확인한다. 0이거나 이상하면 null. */
    Pick parsePick(String json, int size) {
        try {
            JsonNode j = mapper.readTree(json);
            int pick = j.path("pick").asInt(0);
            String caption = j.path("caption").asText("").trim();
            if (pick < 1 || pick > size || caption.isEmpty() || caption.length() > 60) return null;
            return new Pick(pick - 1, caption);
        } catch (Exception e) {
            return null;
        }
    }

    static String prompt(String title, String context, List<ImageSource.Candidate> cands) {
        StringBuilder sb = new StringBuilder();
        sb.append("카드 '").append(title).append("'의 본문에서 사진이 깨져서 대신 넣을 사진을 골라야 해.\n")
          .append("아래는 사진이 들어갈 자리 주변 글이야:\n").append(context).append("\n\n후보 사진:\n");
        for (int i = 0; i < cands.size(); i++) sb.append(i + 1).append(") ").append(cands.get(i).description()).append('\n');
        sb.append("\n그 자리 글에 정말 어울리는 후보가 있으면 번호를, 없으면 0을 pick에 넣어. ")
          .append("caption은 사진 설명에 있는 것만으로 25자 안팎, 설명에 없는 사실은 보태지 마.\n")
          .append("JSON만 출력: {\"pick\":0,\"caption\":\"\"}");
        return sb.toString();
    }
}
