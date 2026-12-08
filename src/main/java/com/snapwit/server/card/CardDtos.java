package com.snapwit.server.card;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CardDtos {
    private CardDtos() {}

    /** url은 서버 기준 상대 경로. v 값이 바뀌면 앱의 캐시도 새로 받는다. */
    public record ImageInfo(String url, String author, String license, String sourceUrl) {
        static ImageInfo of(Card c) {
            if (c.getImageUpdatedAt() == null) return null;
            return new ImageInfo("/api/v1/images/" + c.getId() + "?v=" + c.getImageUpdatedAt().getEpochSecond(),
                c.getImageAuthor(), c.getImageLicense(), c.getImageSourceUrl());
        }
    }

    /** 숏츠 피드용. 상세 본문(body)은 넣지 않아 응답을 가볍게 한다. */
    public record CardSummary(UUID id, Integer categoryId, String title, List<String> summary,
                              String shortBody, String point, int viewCount, int likeCount, Instant createdAt,
                              ImageInfo image) {
        static CardSummary of(Card c) {
            return new CardSummary(c.getId(), c.getCategoryId(), c.getTitle(),
                List.of(c.getSummary1(), c.getSummary2(), c.getSummary3()),
                c.getShortBody(), c.getPoint(), c.getViewCount(), c.getLikeCount(), c.getCreatedAt(),
                ImageInfo.of(c));
        }
    }

    public record CardPage(List<CardSummary> items, String nextCursor) {}

    public record SourceInfo(String name, String domain, String url, String title) {}

    public record CardDetail(CardSummary card, String body, boolean liked, List<String> tags, List<SourceInfo> sources) {}
}
