package com.snapwit.server.card;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Set;
import org.junit.jupiter.api.Test;

class BodyImagesTest {
    private static final String BODY = "리드\n\n[[img:1|문어의 팔]]\n\n## 소제목\n문단\n[[img:2|없는 사진]]\n끝";

    @Test
    void keepsLinesForAvailableImages() {
        assertEquals(BODY.replace("\n[[img:2|없는 사진]]", ""), BodyImages.stripMissing(BODY, Set.of(1)));
    }

    @Test
    void removesAllWhenNothingAvailableAndCollapsesBlankLines() {
        assertEquals("리드\n\n## 소제목\n문단\n끝", BodyImages.stripMissing(BODY, Set.of()));
    }

    @Test
    void ignoresNullAndBodiesWithoutMarkers() {
        assertEquals(null, BodyImages.stripMissing(null, Set.of()));
        assertEquals("글", BodyImages.stripMissing("글", Set.of()));
    }

    @Test
    void doesNotTouchInlineMentions() {
        String s = "문장 중간의 [[img:9|x]] 표기는 그대로";
        assertEquals(s, BodyImages.stripMissing(s, Set.of()));
    }
}
