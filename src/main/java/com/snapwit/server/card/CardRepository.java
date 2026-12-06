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
    @Query("select c from Card c where (:before is null or c.createdAt < :before) order by c.createdAt desc")
    List<Card> feed(@Param("before") Instant before, Pageable page);

    @Query("select c from Card c where c.categoryId in :cats and (:before is null or c.createdAt < :before) order by c.createdAt desc")
    List<Card> feedByCategories(@Param("cats") Collection<Integer> cats, @Param("before") Instant before, Pageable page);

    @Modifying
    @Query("update Card c set c.viewCount = c.viewCount + 1 where c.id = :id")
    int incrementView(@Param("id") UUID id);

    @Modifying
    @Query("update Card c set c.likeCount = c.likeCount + :delta where c.id = :id")
    int addLike(@Param("id") UUID id, @Param("delta") int delta);
}
