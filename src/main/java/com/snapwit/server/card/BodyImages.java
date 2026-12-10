package com.snapwit.server.card;

import java.util.Set;
import java.util.regex.Pattern;

/** 본문의 [[img:N|캡션]] 줄 처리. 이미지가 없거나 깨졌으면 줄을 지워서 앱이 빈 자리를 다루지 않게 한다. */
public final class BodyImages {
    private BodyImages() {}

    private static final Pattern LINE = Pattern.compile("^\\s*\\[\\[img:(\\d+)(?:\\|[^\\]]*)?\\]\\]\\s*$");

    public static String stripMissing(String body, Set<Integer> available) {
        if (body == null || !body.contains("[[img:")) return body;
        StringBuilder out = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            var m = LINE.matcher(line);
            if (m.matches() && !available.contains(Integer.parseInt(m.group(1)))) continue;
            if (out.length() > 0) out.append('\n');
            out.append(line);
        }
        return out.toString().replaceAll("\n{3,}", "\n\n");
    }
}
