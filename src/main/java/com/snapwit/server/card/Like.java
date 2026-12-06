package com.snapwit.server.card;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "likes")
@IdClass(Like.Key.class)
public class Like {
    @Id @Column(name = "user_id") private UUID userId;
    @Id @Column(name = "card_id") private UUID cardId;
    @Column(name = "created_at") private Instant createdAt = Instant.now();

    protected Like() {}
    public Like(UUID userId, UUID cardId) { this.userId = userId; this.cardId = cardId; }

    public record Key(UUID userId, UUID cardId) implements Serializable {}
}
