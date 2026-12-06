package com.snapwit.server.card;

import com.snapwit.server.common.ApiException;
import com.snapwit.server.card.CardDtos.*;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CardService {
    private static final int MAX_LIMIT = 50;

    private final CardRepository cards;
    private final LikeRepository likes;

    public CardService(CardRepository cards, LikeRepository likes) {
        this.cards = cards;
        this.likes = likes;
    }

    @Transactional(readOnly = true)
    public CardPage feed(Collection<Integer> categories, String cursor, int limit) {
        int size = Math.min(Math.max(limit, 1), MAX_LIMIT);
        Instant before = cursor == null || cursor.isBlank() ? null : Instant.parse(cursor);
        var page = PageRequest.of(0, size);
        List<Card> found = categories == null || categories.isEmpty()
            ? cards.feed(before, page)
            : cards.feedByCategories(categories, before, page);
        String next = found.size() == size ? found.get(found.size() - 1).getCreatedAt().toString() : null;
        return new CardPage(found.stream().map(CardSummary::of).toList(), next);
    }

    @Transactional(readOnly = true)
    public CardDetail detail(UUID id, UUID userIdOrNull) {
        Card c = cards.findById(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다"));
        boolean liked = userIdOrNull != null && likes.existsByUserIdAndCardId(userIdOrNull, id);
        return new CardDetail(CardSummary.of(c), c.getBody(), liked);
    }

    @Transactional
    public void view(UUID id) {
        if (cards.incrementView(id) == 0) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
    }

    /** PUT은 여러 번 불러도 결과가 같다(이미 좋아요면 그대로). */
    @Transactional
    public void like(UUID userId, UUID cardId) {
        if (!cards.existsById(cardId)) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        if (likes.existsByUserIdAndCardId(userId, cardId)) return;
        likes.save(new Like(userId, cardId));
        cards.addLike(cardId, 1);
    }

    @Transactional
    public void unlike(UUID userId, UUID cardId) {
        if (likes.deleteByUserIdAndCardId(userId, cardId) > 0) cards.addLike(cardId, -1);
    }

    @Transactional(readOnly = true)
    public List<CardSummary> liked(UUID userId) {
        return likes.likedCards(userId).stream().map(CardSummary::of).toList();
    }
}
