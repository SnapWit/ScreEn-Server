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
        return new CardGenerationService(p -> aiJson, src, t -> java.util.List.of(), null, new ObjectMapper());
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

    private static final java.util.List<ImageSource.Candidate> CANDS = java.util.List.of(
        new ImageSource.Candidate(1, "https://upload.wikimedia.org/a.jpg", "a", "CC BY 4.0", "s", "d1"),
        new ImageSource.Candidate(2, "https://upload.wikimedia.org/b.jpg", "b", "CC0", "s", "d2"));

    @Test
    void keepsOnlyKnownUniqueImageMarkers() {
        String body = "리드\n\n[[img:1|가]]\n\n[[img:1|또]]\n\n[[img:7|없음]]\n\n[[img:2|나]]\n끝";
        String out = CardGenerationService.keepUsedImages(body, CANDS);
        assertEquals(java.util.List.of(1, 2), CardGenerationService.usedImages(out));
        assertTrue(!out.contains("img:7") && !out.contains("또"));
    }

    @Test
    void noMarkersIsFine() {
        assertEquals("글만\n있어요", CardGenerationService.keepUsedImages("글만\n있어요", CANDS));
        assertTrue(CardGenerationService.imageRules(java.util.List.of()).contains("쓰지 마"));
    }

    @Test
    void commonsParserFiltersLicenseAndAuthor() throws Exception {
        String j = "{\"query\":{\"pages\":{"
            + "\"1\":{\"index\":1,\"title\":\"File:A.jpg\",\"imageinfo\":[{\"mime\":\"image/jpeg\",\"width\":2000,\"thumburl\":\"https://upload.wikimedia.org/t/A.jpg\",\"descriptionurl\":\"https://commons.wikimedia.org/wiki/File:A.jpg\",\"extmetadata\":{\"LicenseShortName\":{\"value\":\"CC BY-SA 4.0\"},\"Artist\":{\"value\":\"<a>Kim</a>\"},\"ImageDescription\":{\"value\":\"<b>문어</b>\"}}}]},"
            + "\"2\":{\"index\":2,\"title\":\"File:B.jpg\",\"imageinfo\":[{\"mime\":\"image/jpeg\",\"width\":2000,\"thumburl\":\"https://upload.wikimedia.org/t/B.jpg\",\"extmetadata\":{\"LicenseShortName\":{\"value\":\"CC BY-NC 4.0\"},\"Artist\":{\"value\":\"x\"}}}]},"
            + "\"3\":{\"index\":3,\"title\":\"File:C.svg\",\"imageinfo\":[{\"mime\":\"image/svg+xml\",\"width\":2000,\"extmetadata\":{}}]}}}}";
        var out = new CommonsImageClient(new ObjectMapper()).parse(new ObjectMapper().readTree(j));
        assertEquals(1, out.size());
        assertEquals("Kim", out.get(0).author());
        assertEquals("문어", out.get(0).description());
    }
}
