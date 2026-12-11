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

    /** 두 글에서 공백과 문장부호를 뺀 뒤 가장 길게 이어서 같은 부분의 글자 수. */
    public static int longestRun(String text, String source) {
        String t = squash(text), s = squash(source);
        if (t.isEmpty() || s.isEmpty()) return 0;
        int[] prev = new int[s.length() + 1];
        int best = 0;
        for (int i = 1; i <= t.length(); i++) {
            int[] cur = new int[s.length() + 1];
            char c = t.charAt(i - 1);
            for (int j = 1; j <= s.length(); j++) {
                if (c == s.charAt(j - 1)) {
                    cur[j] = prev[j - 1] + 1;
                    if (cur[j] > best) best = cur[j];
                }
            }
            prev = cur;
        }
        return best;
    }
}
