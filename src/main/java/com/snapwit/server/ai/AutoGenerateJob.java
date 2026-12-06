package com.snapwit.server.ai;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 카드가 아직 없는 "지금 화제" 주제(trending_topics.card_id is null)를 골라 카드로 만든다.
 * 화제 주제를 어디서 뽑을지는 아직 정해지지 않아서, 지금은 관리자 API로 넣은 주제를 처리한다.
 * 무료 한도를 아끼려고 한 번에 몇 개만 돌린다. AUTO_GENERATE_ENABLED=true 로 켠다(기본 꺼짐).
 */
@Component
public class AutoGenerateJob {
    private static final Logger log = LoggerFactory.getLogger(AutoGenerateJob.class);

    private final JdbcClient jdbc;
    private final CardGenerationService generator;
    private final AiProperties props;

    public AutoGenerateJob(JdbcClient jdbc, CardGenerationService generator, AiProperties props) {
        this.jdbc = jdbc;
        this.generator = generator;
        this.props = props;
    }

    record Topic(UUID id, String topic) {}

    @Scheduled(cron = "0 30 3 * * *", zone = "Asia/Seoul")
    public void scheduled() {
        if (props.autoGenerateEnabled()) run();
    }

    public int run() {
        List<Topic> topics = jdbc.sql("""
            select id, topic from trending_topics where card_id is null and expires_at > now()
            order by rank limit :n""").param("n", Math.max(props.autoGeneratePerRun(), 1))
            .query((rs, i) -> new Topic(rs.getObject(1, UUID.class), rs.getString(2))).list();
        int made = 0;
        for (Topic t : topics) {
            try {
                var r = generator.generate(t.topic(), null);
                jdbc.sql("update trending_topics set card_id = :c where id = :id").param("c", r.cardId()).param("id", t.id()).update();
                made++;
            } catch (Exception e) {
                log.warn("카드 자동 생성 실패 '{}': {}", t.topic(), e.getMessage());
            }
        }
        log.info("카드 자동 생성 {}건", made);
        return made;
    }
}
