package com.snapwit.server.card;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "cards")
public class Card {
    @Id private UUID id;
    @Column(name = "category_id") private Integer categoryId;
    private String title;
    @Column(name = "summary_1") private String summary1;
    @Column(name = "summary_2") private String summary2;
    @Column(name = "summary_3") private String summary3;
    @Column(name = "short_body") private String shortBody;
    private String point;
    private String body;
    @Column(name = "view_count") private int viewCount;
    @Column(name = "like_count") private int likeCount;
    @Column(name = "created_at") private Instant createdAt;
    @Column(name = "image_source_url", insertable = false, updatable = false) private String imageSourceUrl;
    @Column(name = "image_author", insertable = false, updatable = false) private String imageAuthor;
    @Column(name = "image_license", insertable = false, updatable = false) private String imageLicense;
    @Column(name = "image_updated_at", insertable = false, updatable = false) private Instant imageUpdatedAt;

    protected Card() {}

    public UUID getId() { return id; }
    public Integer getCategoryId() { return categoryId; }
    public String getTitle() { return title; }
    public String getSummary1() { return summary1; }
    public String getSummary2() { return summary2; }
    public String getSummary3() { return summary3; }
    public String getShortBody() { return shortBody; }
    public String getPoint() { return point; }
    public String getBody() { return body; }
    public int getViewCount() { return viewCount; }
    public int getLikeCount() { return likeCount; }
    public Instant getCreatedAt() { return createdAt; }
    public String getImageSourceUrl() { return imageSourceUrl; }
    public String getImageAuthor() { return imageAuthor; }
    public String getImageLicense() { return imageLicense; }
    public Instant getImageUpdatedAt() { return imageUpdatedAt; }
}
