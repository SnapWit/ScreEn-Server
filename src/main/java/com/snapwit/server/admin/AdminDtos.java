package com.snapwit.server.admin;

import java.util.List;
import java.util.UUID;

public final class AdminDtos {
    private AdminDtos() {}

    public record SourceRef(String domain, String url, String title) {}

    public record CardBody(Integer categoryId, String title, List<String> summary, String shortBody, String point,
                           String body, List<String> tags, List<SourceRef> sources) {}

    public record ImageBody(String imageUrl, String author, String license, String sourceUrl) {}

    public record QuizBody(UUID cardId, String type, String question, String shortTitle, Boolean answerOx,
                           List<String> answers, String hint, String explanation) {}
}
