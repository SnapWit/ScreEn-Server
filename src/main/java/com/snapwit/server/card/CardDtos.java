package com.snapwit.server.card;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CardDtos {
    private CardDtos() {}

    /** 숏츠 피드용. 상세 본문(body)은 넣지 않아 응답을 가볍게 한다. */
    public record CardSummary(UUID id, Integer categoryId, String title, List<String> summary,
                              String shortBody, String point, int viewCount, int likeCount, Instant createdAt) {
        static CardSummary of(Card c) {
            return new CardSummary(c.getId(), c.getCategoryId(), c.getTitle(),
                List.of(c.getSummary1(), c.getSummary2(), c.getSummary3()),
                c.getShortBody(), c.getPoint(), c.getViewCount(), c.getLikeCount(), c.getCreatedAt());
        }
    }

    public record CardPage(List<CardSummary> items, String nextCursor) {}

    public record SourceInfo(String name, String domain, String url, String title) {}

    public record CardDetail(CardSummary card, String body, boolean liked, List<String> tags, List<SourceInfo> sources) {}
}
