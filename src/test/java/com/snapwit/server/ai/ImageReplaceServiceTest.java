package com.snapwit.server.ai;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class ImageReplaceServiceTest {
    private final ImageReplaceService s = new ImageReplaceService(null, null, null, null, new ObjectMapper());
    private static final String BODY = "리드\n\n## 소제목\n앞 문단\n\n[[img:2|옛 캡션]]\n\n뒤 문단\n끝";

    @Test
    void contextHasSurroundingParagraphs() {
        String c = ImageReplaceService.context(BODY, 2);
        assertTrue(c.contains("앞 문단") && c.contains("뒤 문단") && c.contains("[사진 자리]"));
        assertNull(ImageReplaceService.context(BODY, 3));
    }

    @Test
    void captionReplacedOnlyOnThatLine() {
        String out = ImageReplaceService.withCaption(BODY, 2, "새 | 캡션]");
        assertTrue(out.contains("[[img:2|새   캡션]]") && !out.contains("옛 캡션"));
    }

    @Test
    void pickIsValidated() {
        assertNull(s.parsePick("{\"pick\":0,\"caption\":\"x\"}", 3));
        assertNull(s.parsePick("{\"pick\":4,\"caption\":\"x\"}", 3));
        assertNull(s.parsePick("{\"pick\":1,\"caption\":\"\"}", 3));
        assertNull(s.parsePick("oops", 3));
        assertEquals(1, s.parsePick("{\"pick\":2,\"caption\":\"x\"}", 3).index());
    }

    @Test
    void coverPromptListsCandidates() {
        var c = new ImageSource.Candidate(1, "u", "a", "CC0", "s", "문어 사진");
        String p = ImageReplaceService.coverPrompt("문어", "요약", java.util.List.of(c));
        assertTrue(p.contains("1) 문어 사진") && p.contains("대표 사진"));
    }
}
