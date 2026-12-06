package com.snapwit.server.card;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CardRepository extends JpaRepository<Card, UUID> {

    /** 숏츠 피드: 최신순 + 커서(마지막 카드의 created_at) */
    @Query("select c from Card c where c.createdAt < :before order by c.createdAt desc")
    List<Card> feed(@Param("before") Instant before, Pageable page);

    @Query("select c from Card c where c.categoryId in :cats and c.createdAt < :before order by c.createdAt desc")
    List<Card> feedByCategories(@Param("cats") Collection<Integer> cats, @Param("before") Instant before, Pageable page);

    @Modifying
    @Query("update Card c set c.viewCount = c.viewCount + 1 where c.id = :id")
    int incrementView(@Param("id") UUID id);

    @Modifying
    @Query("update Card c set c.likeCount = c.likeCount + :delta where c.id = :id")
    int addLike(@Param("id") UUID id, @Param("delta") int delta);

    /** 관심 분야에서 랜덤 1장 (categories가 비면 전체) */
    @Query(value = "select * from cards where (:all = true or category_id in (:cats)) order by random() limit 1", nativeQuery = true)
    List<Card> random(@Param("all") boolean all, @Param("cats") Collection<Integer> cats);

    /** 좋아요 많은 카드: 최근 :days일 하루 집계 합 */
    @Query(value = """
        select c.* from cards c join (select card_id, sum(likes) n from card_daily_stats
          where day >= :since group by card_id) s on s.card_id = c.id
        order by s.n desc, c.like_count desc limit :lim""", nativeQuery = true)
    List<Card> topLikedSince(@Param("since") java.time.LocalDate since, @Param("lim") int limit);

    @Query(value = "select * from cards order by like_count desc, created_at desc limit :lim", nativeQuery = true)
    List<Card> topLikedAllTime(@Param("lim") int limit);

    /** 지금 화제 1순위: AI가 뽑은 trending_topics (만료 전, 카드 연결됨) */
    @Query(value = """
        select c.* from trending_topics t join cards c on c.id = t.card_id
        where t.expires_at > now() order by t.rank limit :lim""", nativeQuery = true)
    List<Card> trendingTopics(@Param("lim") int limit);

    /** 부족하면 최근 며칠 조회+좋아요 합으로 채움 (기간과 식은 임시) */
    @Query(value = """
        select c.* from cards c join (select card_id, sum(views + likes) n from card_daily_stats
          where day >= :since group by card_id) s on s.card_id = c.id
        order by s.n desc limit :lim""", nativeQuery = true)
    List<Card> trendingByStats(@Param("since") java.time.LocalDate since, @Param("lim") int limit);

    /** 같은 태그를 많이 공유하는 카드 */
    @Query(value = """
        select c.* from cards c join (select ct.card_id, count(*) n from card_tags ct
          where ct.tag_id in (select tag_id from card_tags where card_id = :id) and ct.card_id <> :id
          group by ct.card_id) m on m.card_id = c.id
        order by m.n desc, c.created_at desc limit :lim""", nativeQuery = true)
    List<Card> related(@Param("id") UUID id, @Param("lim") int limit);

    /** 제목·태그 검색 */
    @Query(value = """
        select distinct c.* from cards c
        left join card_tags ct on ct.card_id = c.id left join tags t on t.id = ct.tag_id
        where c.title ilike concat('%', :q, '%') or t.name ilike concat('%', :q, '%')
        order by c.created_at desc limit :lim""", nativeQuery = true)
    List<Card> search(@Param("q") String q, @Param("lim") int limit);
}
