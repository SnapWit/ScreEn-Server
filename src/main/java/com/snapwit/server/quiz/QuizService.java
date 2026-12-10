package com.snapwit.server.quiz;

import com.snapwit.server.common.ApiException;
import com.snapwit.server.common.Days;
import java.sql.Array;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuizService {
    public static final int BASE_LIMIT = 5;
    public static final int REWARD_EXTRA = 10;
    static final int KEEP_DAYS = 90;
    static final int KEEP_COUNT = 500;

    private final JdbcClient jdbc;

    public QuizService(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** 정답은 내려주지 않는다. 판정은 서버가 한다(Notion 미정 항목을 서버 판정으로 잠정 결정). */
    public record QuizView(UUID id, UUID cardId, String type, String question, String shortTitle, String hint) {}
    public record Today(int limit, int solved, boolean rewardClaimed, List<QuizView> quizzes) {}
    public record AttemptResult(boolean correct, String correctAnswer, String explanation, UUID cardId, int solved, int limit) {}
    /** 게스트도 쓸 수 있는 채점 결과. 아무것도 저장하지 않는다. */
    public record CheckResult(boolean correct, String correctAnswer, String explanation, UUID cardId) {}
    public record AttemptItem(UUID id, UUID quizId, UUID cardId, String shortTitle, String question, String myAnswer,
                              boolean correct, String correctAnswer, String explanation, Instant solvedAt) {}

    private record Daily(int solved, boolean rewarded) {}

    private Daily daily(UUID uid, LocalDate day) {
        return jdbc.sql("select solved_count, reward_claimed from quiz_daily where user_id = :u and day = :d")
            .param("u", uid).param("d", day)
            .query((rs, i) -> new Daily(rs.getInt(1), rs.getBoolean(2))).optional().orElse(new Daily(0, false));
    }

    private static int limitOf(Daily d) { return BASE_LIMIT + (d.rewarded() ? REWARD_EXTRA : 0); }

    /** GET /quiz/today. 게스트도 받을 수 있지만 기록은 저장하지 않는다. */
    @Transactional(readOnly = true)
    public Today today(UUID uidOrNull) {
        LocalDate day = Days.today();
        Daily d = uidOrNull == null ? new Daily(0, false) : daily(uidOrNull, day);
        int remaining = Math.max(limitOf(d) - d.solved(), 0);
        // 날짜로 섞은 고정 순서 → 새로고침해도 같은 문제. 오늘 이미 푼 문제는 제외.
        List<QuizView> quizzes = jdbc.sql("""
            select q.id, q.card_id, q.type, q.question, q.short_title, q.hint from quizzes q
            where cast(:u as uuid) is null or not exists (select 1 from quiz_attempts a
              where a.user_id = :u and a.quiz_id = q.id and (a.solved_at at time zone 'Asia/Seoul')::date = :d)
            order by md5(q.id::text || :d::text) limit :n""")
            .param("u", uidOrNull).param("d", day).param("n", remaining)
            .query((rs, i) -> new QuizView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6))).list();
        return new Today(limitOf(d), d.solved(), d.rewarded(), quizzes);
    }

    private record Quiz(UUID cardId, String type, Boolean answerOx, List<String> answers, String explanation) {}

    private Quiz load(UUID id) {
        return jdbc.sql("select card_id, type, answer_ox, answers, explanation from quizzes where id = :id").param("id", id)
            .query((rs, i) -> {
                Array arr = rs.getArray("answers");
                List<String> answers = null;
                try {
                    if (arr != null) answers = Arrays.asList((String[]) arr.getArray());
                } catch (SQLException e) { throw new IllegalStateException(e); }
                Boolean ox = (Boolean) rs.getObject("answer_ox");
                return new Quiz(rs.getObject("card_id", UUID.class), rs.getString("type"), ox, answers, rs.getString("explanation"));
            }).optional().orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "문제를 찾을 수 없습니다"));
    }

    static String normalize(String s) { return s == null ? "" : s.replaceAll("\\s+", "").toLowerCase(); }

    static boolean judge(Quiz q, String answer) {
        if ("ox".equals(q.type())) {
            String a = answer == null ? "" : answer.trim().toUpperCase();
            return (a.equals("O") && Boolean.TRUE.equals(q.answerOx())) || (a.equals("X") && Boolean.FALSE.equals(q.answerOx()));
        }
        return q.answers().stream().anyMatch(x -> normalize(x).equals(normalize(answer)));
    }

    private static String shown(Quiz q) {
        return "ox".equals(q.type()) ? (Boolean.TRUE.equals(q.answerOx()) ? "O" : "X") : String.join(", ", q.answers());
    }

    /** POST /quiz/{id}/check. 게스트용 채점: 저장도 횟수 차감도 하지 않는다. */
    @Transactional(readOnly = true)
    public CheckResult check(UUID quizId, String answer) {
        if (answer == null || answer.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "답을 입력해 주세요");
        Quiz q = load(quizId);
        return new CheckResult(judge(q, answer), shown(q), q.explanation(), q.cardId());
    }

    /** POST /quiz/{id}/attempt */
    @Transactional
    public AttemptResult attempt(UUID uid, UUID quizId, String answer) {
        if (answer == null || answer.isBlank()) throw new ApiException(HttpStatus.BAD_REQUEST, "답을 입력해 주세요");
        Quiz q = load(quizId);
        LocalDate day = Days.today();
        // 같은 날 동시 제출을 직렬화하려고 오늘 행을 먼저 만들고 잠근다
        jdbc.sql("insert into quiz_daily (user_id, day) values (:u, :d) on conflict do nothing")
            .param("u", uid).param("d", day).update();
        Daily d = jdbc.sql("select solved_count, reward_claimed from quiz_daily where user_id = :u and day = :d for update")
            .param("u", uid).param("d", day)
            .query((rs, i) -> new Daily(rs.getInt(1), rs.getBoolean(2))).single();
        if (d.solved() >= limitOf(d))
            throw new ApiException(HttpStatus.CONFLICT, "오늘 풀 수 있는 문제를 모두 풀었어요");
        boolean correct = judge(q, answer);
        jdbc.sql("insert into quiz_attempts (id, user_id, quiz_id, my_answer, is_correct) values (:id, :u, :q, :a, :c)")
            .param("id", UUID.randomUUID()).param("u", uid).param("q", quizId).param("a", answer.trim()).param("c", correct).update();
        jdbc.sql("update quiz_daily set solved_count = solved_count + 1 where user_id = :u and day = :d")
            .param("u", uid).param("d", day).update();
        trim(uid);
        return new AttemptResult(correct, shown(q), q.explanation(), q.cardId(), d.solved() + 1, limitOf(d));
    }

    private void trim(UUID uid) {
        jdbc.sql("delete from quiz_attempts where user_id = :u and solved_at < now() - make_interval(days => :d)")
            .param("u", uid).param("d", KEEP_DAYS).update();
        jdbc.sql("delete from quiz_attempts where id in (select id from quiz_attempts where user_id = :u order by solved_at desc offset :n)")
            .param("u", uid).param("n", KEEP_COUNT).update();
    }

    /** POST /quiz/reward. TODO: AdMob 서버 측 검증(SSV)은 미정. 지금은 하루 1회만 허용. */
    @Transactional
    public Today claimReward(UUID uid) {
        LocalDate day = Days.today();
        jdbc.sql("insert into quiz_daily (user_id, day) values (:u, :d) on conflict do nothing")
            .param("u", uid).param("d", day).update();
        int changed = jdbc.sql("update quiz_daily set reward_claimed = true where user_id = :u and day = :d and reward_claimed = false")
            .param("u", uid).param("d", day).update();
        if (changed == 0) throw new ApiException(HttpStatus.CONFLICT, "오늘 보상은 이미 받았어요");
        return today(uid);
    }

    /** GET /me/attempts?correct=true|false (생략하면 전체) */
    @Transactional(readOnly = true)
    public List<AttemptItem> attempts(UUID uid, Boolean correct, int limit) {
        var sql = new StringBuilder("""
            select a.id, a.quiz_id, q.card_id, q.short_title, q.question, a.my_answer, a.is_correct, a.solved_at,
                   q.type, q.answer_ox, q.answers, q.explanation
            from quiz_attempts a join quizzes q on q.id = a.quiz_id where a.user_id = :u""");
        if (correct != null) sql.append(" and a.is_correct = :c");
        sql.append(" order by a.solved_at desc limit :n");
        var spec = jdbc.sql(sql.toString()).param("u", uid).param("n", Math.min(Math.max(limit, 1), 100));
        if (correct != null) spec = spec.param("c", correct);
        return new ArrayList<>(spec.query((rs, i) -> {
            Quiz q;
            try {
                Array arr = rs.getArray(11);
                List<String> answers = arr == null ? null : Arrays.asList((String[]) arr.getArray());
                Boolean ox = (Boolean) rs.getObject(10);
                q = new Quiz(rs.getObject(3, UUID.class), rs.getString(9), ox, answers, rs.getString(12));
            } catch (SQLException e) { throw new IllegalStateException(e); }
            return new AttemptItem(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), q.cardId(),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getBoolean(7), shown(q), q.explanation(),
                rs.getTimestamp(8).toInstant());
        }).list());
    }

    @Transactional
    public void deleteAttempt(UUID uid, UUID id) {
        jdbc.sql("delete from quiz_attempts where id = :id and user_id = :u").param("id", id).param("u", uid).update();
    }

    @Transactional
    public void deleteAllAttempts(UUID uid) {
        jdbc.sql("delete from quiz_attempts where user_id = :u").param("u", uid).update();
    }
}
