package com.snapwit.server.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.snapwit.server.admin.AdminCardService;
import com.snapwit.server.admin.AdminDtos.*;
import com.snapwit.server.common.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * 주제 하나 → 출처 글 읽기 → AI 한 번 호출(카드 + 퀴즈) → 검증 → 저장.
 * AI 호출은 한 번이라 비용은 입력(출처 읽기)이 대부분이다.
 */
@Service
public class CardGenerationService {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CardGenerationService.class);
    private final TextGenerator ai;
    private final ArticleSource articles;
    private final AdminCardService store;
    private final ObjectMapper mapper;
    private final ImageSource images;

    public CardGenerationService(TextGenerator ai, ArticleSource articles, ImageSource images, AdminCardService store,
                                 ObjectMapper mapper) {
        this.ai = ai;
        this.articles = articles;
        this.images = images;
        this.store = store;
        this.mapper = mapper;
    }

    /** 카드 글의 12글자 조각 중 출처 글에도 있는 비율이 이 값을 넘으면 베낀 것으로 본다. */
    static final double MAX_OVERLAP = 0.15;
    /** 출처 글과 이어서 같은 글자가 이만큼 넘으면(공백, 부호 제외) 한 문장을 그대로 옮긴 것으로 본다. 사람이 다시 쓴 카드 8장은 최대 28자였다. */
    static final int MAX_RUN = 50;
    static final String RETRY_NOTE = "\n\n[다시 쓰기] 앞선 결과가 출처 글과 문장이 너무 비슷했어. 사실만 가져오고 문장은 완전히 새로 써서 JSON만 다시 출력해.\n";

    static boolean tooSimilar(Draft d, String source) {
        String text = d.body + "\n" + d.shortBody;
        double overlap = TextSimilarity.overlap(text, source);
        int run = TextSimilarity.longestRun(text, source);
        log.info("출처 글과의 유사도: 겹침 {}%, 최장 연속 일치 {}자 ({})", Math.round(overlap * 1000) / 10.0, run, d.title);
        return overlap > MAX_OVERLAP || run > MAX_RUN;
    }

    static final int MIN_BODY = 1200;
    static final int MIN_SHORT_BODY = 500;

    public record Result(UUID cardId, List<UUID> quizIds) {}

    public Result generate(String topic, Integer categoryId) {
        if (topic == null || topic.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "주제가 필요해요");
        var article = articles.find(topic.trim())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "출처 글을 찾지 못했어요: " + topic));
        List<ImageSource.Candidate> candidates = images.find(article.title());
        String prompt = prompt(article, candidates);
        Draft d = parse(ai.generateJson(prompt));
        if (tooSimilar(d, article.text())) {
            d = parse(ai.generateJson(prompt + RETRY_NOTE));
            if (tooSimilar(d, article.text()))
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 글이 출처 글과 너무 비슷해서 저장하지 않았어요: " + topic);
        }
        String body = keepUsedImages(d.body, candidates);
        UUID cardId = store.createCard(new CardBody(categoryId, d.title, d.summary, d.shortBody, d.point, body, d.tags,
            List.of(new SourceRef(article.domain(), article.url(), article.title()))));
        for (int n : usedImages(body)) {
            var c = candidates.get(n - 1);
            store.setBodyImage(cardId, n, new ImageBody(c.url(), c.author(), c.license(), c.sourceUrl()));
        }
        List<UUID> quizIds = new ArrayList<>();
        for (QuizBody q : d.quizzes) {
            quizIds.add(store.createQuiz(new QuizBody(cardId, q.type(), q.question(), q.shortTitle(), q.answerOx(),
                q.answers(), q.hint(), q.explanation())));
        }
        return new Result(cardId, quizIds);
    }

    private static final java.util.regex.Pattern IMG_LINE =
        java.util.regex.Pattern.compile("^\\s*\\[\\[img:(\\d+)(?:\\|[^\\]]*)?\\]\\]\\s*$");

    /** 본문에 남은 [[img:N|캡션]] 줄의 번호들. */
    static List<Integer> usedImages(String body) {
        List<Integer> out = new ArrayList<>();
        for (String line : body.split("\n")) {
            var m = IMG_LINE.matcher(line);
            if (m.matches()) out.add(Integer.parseInt(m.group(1)));
        }
        return out;
    }

    /** AI가 후보에 없는 번호나 같은 번호를 또 쓰면 그 줄을 지운다. 사진은 글에 꼭 필요하지 않다. */
    static String keepUsedImages(String body, List<ImageSource.Candidate> candidates) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        StringBuilder out = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            var m = IMG_LINE.matcher(line);
            if (m.matches()) {
                int n = Integer.parseInt(m.group(1));
                if (n < 1 || n > candidates.size() || !seen.add(n)) continue;
            }
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString().replaceAll("\n{3,}", "\n\n");
    }

    static String imageRules(List<ImageSource.Candidate> cs) {
        if (cs.isEmpty()) return "- 사용할 수 있는 사진이 없어. body에 [[img:...]] 줄을 쓰지 마.\n";
        StringBuilder sb = new StringBuilder(
            "- 아래 '후보 사진' 중 글 내용에 정말 어울리는 것만 body 중간에 넣어. 어울리는 게 없으면 하나도 넣지 마(글만 있어도 좋아).\n"
            + "  넣을 때는 앞뒤에 빈 줄을 두고 한 줄에 '[[img:번호|캡션]]'만 써. 번호는 후보 번호만, 같은 번호는 한 번만 써.\n"
            + "  캡션은 사진 설명에 있는 것만 25자 안팎으로 쓰고 없는 사실은 보태지 마. 작가, 라이선스는 캡션에 쓰지 마.\n"
            + "  shortBody에는 사진 줄을 쓰지 마. 후보 사진:\n");
        for (var c : cs) sb.append("  ").append(c.n()).append(") ").append(c.description()).append('\n');
        return sb.toString();
    }

    static String prompt(ArticleSource.Article a, List<ImageSource.Candidate> cs) {
        return """
            너는 한국어 상식 카드 편집자야. 아래 '출처 글'만 근거로 카드 1장과 퀴즈 2개를 만들어.

            규칙:
            - 출처 글에 없는 사실은 쓰지 마. 문장을 그대로 베끼지 말고 새로 풀어 써.
            - 개인 건강 조언(복용·치료 권유 등)은 쓰지 마.
            - summary는 정확히 3개의 짧은 문장.
            - shortBody는 800~1200자, point는 40자 안팎의 한 문장, body는 1800~3000자야. 숏츠와 상세 모두 스크롤해서 읽을 만큼 충분히 채워.
            - body 구성: 리드 문단, 그다음 소제목 3~4개. 소제목마다 아래 중에서 골라 풍부하게 써:
              무엇인지(정의), 왜 그런지(원리와 배경), 구체적인 예시나 숫자, 흔한 오해, 더 알아볼 점.
              shortBody도 리드와 같은 흐름으로 쓰되 소제목 없이 원리, 예시, 오해를 짧은 문단으로 이어 써.
            - body 표기 규칙: 문단은 빈 줄 없이 줄바꿈으로 나누고, 한 문단은 문장 1~2개로 짧게 써.
              첫 문단은 핵심을 한 문장으로 말하는 리드야. 내용이 바뀌는 곳은 '## 소제목' 줄로 나눠(2~3개).
              핵심 용어는 **굵게** 표시(문단당 1개 이하). 꼭 기억할 내용 한 곳은 '> ' 로 시작하는 줄로 써.
              강조 장치(어울릴 때만 쓰고 억지로 넣지 마. 하나도 없어도 좋아. 모두 body에서만 써):
              · 큰 숫자: 핵심 수치가 있을 때 한 줄에 '[[big:값|단위|설명]]'만 써(예 '[[big:3|개|문어의 심장 수. 사람은 한 개예요.]]').
                단위와 설명은 생략 가능. 빈 줄 없이 두 줄을 이어 쓰면 나란히 보여. body에 최대 2개.
              · '> [!잠깐]' 줄 다음 줄부터 '> 내용': 놓치기 쉬운 짧은 덧붙임 1~2문장. body에 최대 1개.
              · '> [!오해]' 줄 다음 줄부터 '> ~~틀린 말~~' 한 줄, 이어서 '> 바로잡는 설명' 줄. body에 최대 1개.
              · '> 내용'만 쓰면 '알아 두세요' 상자. '[!...]'는 잠깐, 오해만 써.
              shortBody에는 ##, [[big:, [[img:, [!, 표, 번호 목록, 가로줄을 쓰지 말고, **굵게**, 점 목록, '> ' 상자 1개까지만 써.
            %s- tags는 관련 키워드 3~5개.
            - quizzes는 정확히 2개: 하나는 type "ox"(answerOx에 true/false), 하나는 type "short"(answers에 정답 문자열 배열, hint 포함).
              각 퀴즈에 question, shortTitle(15자 이내), explanation을 넣어.

            JSON만 출력해. 형식:
            {"title":"","summary":["","",""],"shortBody":"","point":"","body":"","tags":[""],
             "quizzes":[{"type":"ox","question":"","shortTitle":"","answerOx":true,"explanation":""},
                        {"type":"short","question":"","shortTitle":"","answers":[""],"hint":"","explanation":""}]}

            출처 제목: %s
            출처 글:
            %s
            """.formatted(imageRules(cs), a.title(), a.text());
    }

    record Draft(String title, List<String> summary, String shortBody, String point, String body,
                         List<String> tags, List<QuizBody> quizzes) {}

    private static String text(JsonNode n, String field) {
        String v = n.path(field).asText("").trim();
        if (v.isEmpty()) throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 결과에 " + field + "이(가) 없어요");
        return v;
    }

    /** AI 응답은 믿지 않고 모양과 길이를 확인한다. 어긋나면 저장하지 않는다. */
    Draft parse(String json) {
        try {
            JsonNode n = mapper.readTree(json);
            List<String> summary = new ArrayList<>();
            n.path("summary").forEach(s -> summary.add(s.asText("").trim()));
            if (summary.size() != 3 || summary.stream().anyMatch(String::isEmpty))
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 요약이 3줄이 아니에요");
            String body = text(n, "body");
            if (body.length() < MIN_BODY) throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 본문이 너무 짧아요");
            String shortBody = text(n, "shortBody");
            if (shortBody.length() < MIN_SHORT_BODY) throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 숏츠 본문이 너무 짧아요");
            List<String> tags = new ArrayList<>();
            n.path("tags").forEach(t -> tags.add(t.asText("").trim()));
            List<QuizBody> quizzes = new ArrayList<>();
            for (JsonNode q : n.path("quizzes")) {
                String type = text(q, "type");
                if ("ox".equals(type)) {
                    if (!q.path("answerOx").isBoolean()) throw new ApiException(HttpStatus.BAD_GATEWAY, "O/X 정답이 없어요");
                    quizzes.add(new QuizBody(null, "ox", text(q, "question"), text(q, "shortTitle"),
                        q.path("answerOx").asBoolean(), null, null, text(q, "explanation")));
                } else if ("short".equals(type)) {
                    List<String> answers = new ArrayList<>();
                    q.path("answers").forEach(a -> { if (!a.asText("").isBlank()) answers.add(a.asText().trim()); });
                    if (answers.isEmpty()) throw new ApiException(HttpStatus.BAD_GATEWAY, "단답형 정답이 없어요");
                    String hint = q.path("hint").asText("").trim();
                    quizzes.add(new QuizBody(null, "short", text(q, "question"), text(q, "shortTitle"), null, answers,
                        hint.isEmpty() ? null : hint, text(q, "explanation")));
                } else {
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "알 수 없는 퀴즈 종류예요");
                }
            }
            if (quizzes.isEmpty()) throw new ApiException(HttpStatus.BAD_GATEWAY, "퀴즈가 없어요");
            return new Draft(text(n, "title"), summary, shortBody, text(n, "point"), body, tags, quizzes);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "AI 응답을 읽지 못했어요");
        }
    }
}
