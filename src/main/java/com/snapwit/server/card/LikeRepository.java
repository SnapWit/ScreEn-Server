package com.snapwit.server.card;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LikeRepository extends JpaRepository<Like, Like.Key> {
    boolean existsByUserIdAndCardId(UUID userId, UUID cardId);

    long deleteByUserIdAndCardId(UUID userId, UUID cardId);

    @Query("select c from Card c, Like l where l.cardId = c.id and l.userId = :uid order by l.createdAt desc")
    List<Card> likedCards(@Param("uid") UUID userId);
}
