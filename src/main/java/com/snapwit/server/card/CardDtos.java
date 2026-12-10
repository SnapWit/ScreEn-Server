package com.snapwit.server.card;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class CardDtos {
    private CardDtos() {}

    /** 숏츠 피드용. 상세 본문(body)은 넣지 않아 응답을 가볍게 한다. */
    public record ImageCredit(String author, String license, String sourceUrl) {}

    /** imageUrl이 null이면(이미지가 없거나 깨짐으로 표시됨) 앱은 분야 아이콘을 보여 준다. */
    public record CardSummary(UUID id, Integer categoryId, String title, List<String> summary,
                              String shortBody, String point, int viewCount, int likeCount, Instant createdAt,
                              String imageUrl, ImageCredit imageCredit) {
        static CardSummary of(Card c) {
            boolean hasImage = c.getImageUrl() != null && !c.getImageUrl().isBlank() && !c.isImageBroken();
            return new CardSummary(c.getId(), c.getCategoryId(), c.getTitle(),
                List.of(c.getSummary1(), c.getSummary2(), c.getSummary3()),
                c.getShortBody(), c.getPoint(), c.getViewCount(), c.getLikeCount(), c.getCreatedAt(),
                hasImage ? c.getImageUrl() : null,
                hasImage ? new ImageCredit(c.getImageAuthor(), c.getImageLicense(), c.getImageSourceUrl()) : null);
        }
    }

    public record CardPage(List<CardSummary> items, String nextCursor) {}

    public record SourceInfo(String name, String domain, String url, String title) {}

    /** 본문 중간 이미지. 본문의 [[img:N|캡션]]이 n으로 이 항목을 가리킨다. */
    public record BodyImage(int n, String url, String author, String license, String sourceUrl) {}

    public record CardDetail(CardSummary card, String body, boolean liked, List<String> tags, List<SourceInfo> sources,
                             List<BodyImage> images) {}
}
