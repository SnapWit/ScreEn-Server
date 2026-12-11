package com.snapwit.server.ai;

import java.util.HashSet;
import java.util.Set;

/** 카드 글이 출처 글을 그대로 옮긴 것은 아닌지 보는 간단한 검사. 공백을 뺀 글자 N-gram이 출처에 얼마나 있는지 센다. */
public final class TextSimilarity {
    private TextSimilarity() {}

    static final int N = 12;

    private static String squash(String s) {
        return s == null ? "" : s.replaceAll("[\\s\\p{Punct}]+", "");
    }

    /** 0~1: text의 N-gram 중 source에도 있는 비율. text가 너무 짧으면 0. */
    public static double overlap(String text, String source) {
        String t = squash(text), s = squash(source);
        if (t.length() < N || s.length() < N) return 0;
        Set<String> grams = new HashSet<>();
        for (int i = 0; i + N <= s.length(); i++) grams.add(s.substring(i, i + N));
        int total = 0, hit = 0;
        for (int i = 0; i + N <= t.length(); i++) {
            total++;
            if (grams.contains(t.substring(i, i + N))) hit++;
        }
        return total == 0 ? 0 : (double) hit / total;
    }
}
