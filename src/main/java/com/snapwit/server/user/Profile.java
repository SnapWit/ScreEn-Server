package com.snapwit.server.user;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "profiles")
public class Profile {
    @Id private UUID id;
    @Column(name = "google_sub") private String googleSub;
    @Column(name = "apple_sub") private String appleSub;
    private String email;
    @Column(name = "display_name") private String displayName;
    @Column(name = "history_paused") private boolean historyPaused;
    @Column(name = "created_at") private Instant createdAt = Instant.now();

    protected Profile() {}

    public static Profile ofGoogle(String sub, String email, String name) {
        Profile p = new Profile();
        p.id = UUID.randomUUID();
        p.googleSub = sub;
        p.email = email;
        p.displayName = name;
        return p;
    }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getDisplayName() { return displayName; }
    public boolean isHistoryPaused() { return historyPaused; }
    public void setHistoryPaused(boolean v) { this.historyPaused = v; }
}
