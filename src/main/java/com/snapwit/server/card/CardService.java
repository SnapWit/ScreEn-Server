package com.snapwit.server.card;

import com.snapwit.server.common.ApiException;
import com.snapwit.server.card.CardDtos.*;
import com.snapwit.server.common.Days;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CardService {
    private static final int MAX_LIMIT = 50;
    private static final Instant FAR_FUTURE = Instant.parse("3000-01-01T00:00:00Z");

    private final CardRepository cards;
    private final LikeRepository likes;
    private final JdbcClient jdbc;

    public CardService(CardRepository cards, LikeRepository likes, JdbcClient jdbc) {
        this.cards = cards;
        this.likes = likes;
        this.jdbc = jdbc;
    }

    /** 하루 집계(card_daily_stats): "지금 화제"와 기간별 좋아요 순위에 쓴다. */
    private void bumpStats(UUID cardId, int views, int likesDelta) {
        jdbc.sql("""
            insert into card_daily_stats (card_id, day, views, likes) values (:id, :day, :v, :l)
            on conflict (card_id, day) do update
              set views = card_daily_stats.views + :v, likes = greatest(card_daily_stats.likes + :l, 0)
            """).param("id", cardId).param("day", Days.today()).param("v", views).param("l", likesDelta).update();
    }

    @Transactional(readOnly = true)
    public CardPage feed(Collection<Integer> categories, String cursor, int limit) {
        int size = Math.min(Math.max(limit, 1), MAX_LIMIT);
        Instant before = cursor == null || cursor.isBlank() ? FAR_FUTURE : Instant.parse(cursor);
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
        List<String> tags = jdbc.sql("""
            select t.name from card_tags ct join tags t on t.id = ct.tag_id
            where ct.card_id = :id order by t.name""").param("id", id).query(String.class).list();
        List<SourceInfo> sources = jdbc.sql("""
            select s.name, s.domain, cs.url, cs.title from card_sources cs join sources s on s.id = cs.source_id
            where cs.card_id = :id order by cs.url""").param("id", id)
            .query((rs, n) -> new SourceInfo(rs.getString("name"), rs.getString("domain"), rs.getString("url"), rs.getString("title")))
            .list();
        List<BodyImage> images = jdbc.sql("""
            select n, url, author, license, source_url from card_images
            where card_id = :id and not broken order by n""").param("id", id)
            .query((rs, i) -> new BodyImage(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)))
            .list();
        String body = BodyImages.stripMissing(c.getBody(), images.stream().map(BodyImage::n).collect(java.util.stream.Collectors.toSet()));
        return new CardDetail(CardSummary.of(c), body, liked, tags, sources, images);
    }

    @Transactional
    public void view(UUID id) {
        if (cards.incrementView(id) == 0) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        bumpStats(id, 1, 0);
    }

    /** PUT은 여러 번 불러도 결과가 같다(이미 좋아요면 그대로). */
    @Transactional
    public void like(UUID userId, UUID cardId) {
        if (!cards.existsById(cardId)) throw new ApiException(HttpStatus.NOT_FOUND, "카드를 찾을 수 없습니다");
        if (likes.existsByUserIdAndCardId(userId, cardId)) return;
        likes.save(new Like(userId, cardId));
        cards.addLike(cardId, 1);
        bumpStats(cardId, 0, 1);
    }

    @Transactional
    public void unlike(UUID userId, UUID cardId) {
        if (likes.deleteByUserIdAndCardId(userId, cardId) > 0) {
            cards.addLike(cardId, -1);
            bumpStats(cardId, 0, -1);
        }
    }

    @Transactional(readOnly = true)
    public List<CardSummary> liked(UUID userId) {
        return likes.likedCards(userId).stream().map(CardSummary::of).toList();
    }

    // ---- 목록형 API (게스트 가능) ----
    private static List<CardSummary> sum(List<Card> l) { return l.stream().map(CardSummary::of).toList(); }

    private static int clamp(int limit) { return Math.min(Math.max(limit, 1), MAX_LIMIT); }

    @Transactional(readOnly = true)
    public CardSummary recommended(Collection<Integer> categories) {
        boolean all = categories == null || categories.isEmpty();
        List<Card> found = cards.random(all, all ? List.of(-1) : categories);
        return found.isEmpty() ? null : CardSummary.of(found.get(0));
    }

    @Transactional(readOnly = true)
    public List<CardSummary> topLiked(String period, int limit) {
        int n = clamp(limit);
        return sum(switch (period) {
            case "week" -> cards.topLikedSince(Days.today().minusDays(7), n);
            case "month" -> cards.topLikedSince(Days.today().minusDays(30), n);
            default -> cards.topLikedAllTime(n);
        });
    }

    @Transactional(readOnly = true)
    public List<CardSummary> trending(int limit) {
        int n = clamp(limit);
        List<Card> result = new java.util.ArrayList<>(cards.trendingTopics(n));
        if (result.size() < n) {
            var have = result.stream().map(Card::getId).collect(java.util.stream.Collectors.toSet());
            for (Card c : cards.trendingByStats(Days.today().minusDays(3), n)) {
                if (result.size() >= n) break;
                if (have.add(c.getId())) result.add(c);
            }
        }
        return sum(result);
    }

    @Transactional(readOnly = true)
    public List<CardSummary> related(UUID id, int limit) { return sum(cards.related(id, clamp(limit))); }

    @Transactional(readOnly = true)
    public List<CardSummary> search(String q, int limit) {
        if (q == null || q.isBlank()) return List.of();
        return sum(cards.search(q.trim(), clamp(limit)));
    }
}
