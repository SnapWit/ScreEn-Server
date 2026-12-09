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
    private final TextGenerator ai;
    private final ArticleSource articles;
    private final AdminCardService store;
    private final ObjectMapper mapper;

    public CardGenerationService(TextGenerator ai, ArticleSource articles, AdminCardService store, ObjectMapper mapper) {
        this.ai = ai;
        this.articles = articles;
        this.store = store;
        this.mapper = mapper;
    }

    static final int MIN_BODY = 1200;
    static final int MIN_SHORT_BODY = 500;

    public record Result(UUID cardId, List<UUID> quizIds) {}

    public Result generate(String topic, Integer categoryId) {
        if (topic == null || topic.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "주제가 필요해요");
        var article = articles.find(topic.trim())
            .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "출처 글을 찾지 못했어요: " + topic));
        Draft d = parse(ai.generateJson(prompt(article)));
        UUID cardId = store.createCard(new CardBody(categoryId, d.title, d.summary, d.shortBody, d.point, d.body, d.tags,
            List.of(new SourceRef(article.domain(), article.url(), article.title()))));
        List<UUID> quizIds = new ArrayList<>();
        for (QuizBody q : d.quizzes) {
            quizIds.add(store.createQuiz(new QuizBody(cardId, q.type(), q.question(), q.shortTitle(), q.answerOx(),
                q.answers(), q.hint(), q.explanation())));
        }
        return new Result(cardId, quizIds);
    }

    static String prompt(ArticleSource.Article a) {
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
              shortBody에는 ## 와 > 를 쓰지 말고, **굵게**만 가끔 써.
            - tags는 관련 키워드 3~5개.
            - quizzes는 정확히 2개: 하나는 type "ox"(answerOx에 true/false), 하나는 type "short"(answers에 정답 문자열 배열, hint 포함).
              각 퀴즈에 question, shortTitle(15자 이내), explanation을 넣어.

            JSON만 출력해. 형식:
            {"title":"","summary":["","",""],"shortBody":"","point":"","body":"","tags":[""],
             "quizzes":[{"type":"ox","question":"","shortTitle":"","answerOx":true,"explanation":""},
                        {"type":"short","question":"","shortTitle":"","answers":[""],"hint":"","explanation":""}]}

            출처 제목: %s
            출처 글:
            %s
            """.formatted(a.title(), a.text());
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
