package com.snapwit.server.ai;

/** AI 호출을 한 곳으로 모아 둔다. Groq·OpenRouter 등으로 바꿀 때 이 인터페이스만 새로 구현하면 된다. */
public interface TextGenerator {
    /** JSON 하나만 돌려주도록 요청하고, 응답 문자열(JSON)을 그대로 돌려준다. */
    String generateJson(String prompt);
}
