package com.snapwit.server.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.snapwit.server.common.ApiException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class CardGenerationServiceTest {
    private static final String LONG = "가".repeat(1300);

    private static CardGenerationService service(String aiJson) {
        ArticleSource src = t -> Optional.of(new ArticleSource.Article(t, "https://ko.wikipedia.org/w/index.php?title=" + t,
            "ko.wikipedia.org", "본문"));
        // 저장소는 이 테스트에서 쓰지 않는다(parse만 검증)
        return new CardGenerationService(p -> aiJson, src, null, new ObjectMapper());
    }

    private static String json(String summary, String quizzes) {
        return "{\"title\":\"문어\",\"summary\":" + summary + ",\"shortBody\":\"" + "나".repeat(600) + "\",\"point\":\"p\",\"body\":\"" + LONG
            + "\",\"tags\":[\"동물\"],\"quizzes\":" + quizzes + "}";
    }

    private static final String OK_QUIZZES = "[{\"type\":\"ox\",\"question\":\"q\",\"shortTitle\":\"s\",\"answerOx\":true,\"explanation\":\"e\"},"
        + "{\"type\":\"short\",\"question\":\"q\",\"shortTitle\":\"s\",\"answers\":[\"세 개\"],\"hint\":\"h\",\"explanation\":\"e\"}]";

    @Test
    void parsesValidResponse() {
        var d = service("").parse(json("[\"a\",\"b\",\"c\"]", OK_QUIZZES));
        assertEquals(3, d.summary().size());
        assertEquals(2, d.quizzes().size());
        assertTrue(d.quizzes().get(0).answerOx());
    }

    @Test
    void rejectsTooShortBodies() {
        String shortBody = json("[\"a\",\"b\",\"c\"]", OK_QUIZZES).replace("\"body\":\"" + LONG, "\"body\":\"" + "가".repeat(200));
        assertThrows(ApiException.class, () -> service("").parse(shortBody));
        String shortShort = json("[\"a\",\"b\",\"c\"]", OK_QUIZZES).replace("나".repeat(600), "나".repeat(100));
        assertThrows(ApiException.class, () -> service("").parse(shortShort));
    }

    @Test
    void rejectsWrongSummaryCount() {
        assertThrows(ApiException.class, () -> service("").parse(json("[\"a\",\"b\"]", OK_QUIZZES)));
    }

    @Test
    void rejectsQuizWithoutAnswer() {
        String bad = "[{\"type\":\"ox\",\"question\":\"q\",\"shortTitle\":\"s\",\"explanation\":\"e\"}]";
        assertThrows(ApiException.class, () -> service("").parse(json("[\"a\",\"b\",\"c\"]", bad)));
    }

    @Test
    void rejectsNonJson() {
        assertThrows(ApiException.class, () -> service("").parse("not json"));
    }
}
