package cc.thonly.essential_bot.game;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 群维度成语接龙会话。
 *
 * <p>规则：接龙者说出的成语首字必须等于上一句尾字，不能重复使用，
 * 同一个人不能连续接两次；超过 {@link #IDLE_TIMEOUT_MS} 无有效接龙自动结束。</p>
 */
@Service
public class IdiomGameService {

    /** 60 秒无人接龙则自动结束。 */
    public static final long IDLE_TIMEOUT_MS = 60_000L;
    /** 每次接龙成功的奖励。 */
    public static final int REWARD_PER_WORD = 20;
    /** 结算时最长接龙者的额外奖励。 */
    public static final int WINNER_BONUS = 100;

    @Autowired
    IdiomLibrary library;

    private final Map<Long, Session> sessions = new ConcurrentHashMap<>();

    public boolean available() {
        return this.library.available();
    }

    /** 开始一局；已有进行中的会话时返回 null。 */
    @Nullable
    public Session start(long groupId) {
        Session existing = this.sessions.get(groupId);
        if (existing != null && !this.expired(existing)) {
            return null;
        }
        String idiom = this.library.random();
        Session session = new Session(idiom);
        this.sessions.put(groupId, session);
        return session;
    }

    @Nullable
    public Session get(long groupId) {
        Session session = this.sessions.get(groupId);
        if (session == null) {
            return null;
        }
        if (this.expired(session)) {
            this.sessions.remove(groupId, session);
            return null;
        }
        return session;
    }

    /** 结束并返回会话（可能为 null），同时清理状态。 */
    @Nullable
    public Session end(long groupId) {
        return this.sessions.remove(groupId);
    }

    /**
     * 尝试接龙。
     *
     * @return 结果；无会话时返回 {@code null}
     */
    @Nullable
    public Turn accept(long groupId, long userId, String text) {
        Session session = this.get(groupId);
        if (session == null) {
            return null;
        }
        String idiom = text == null ? "" : text.trim();
        if (idiom.isEmpty()) {
            return new Turn(SessionStatus.NOT_IDIOM, session);
        }
        if (!this.library.contains(idiom)) {
            return new Turn(SessionStatus.NOT_IDIOM, session);
        }
        if (!IdiomLibrary.firstChar(idiom).equals(IdiomLibrary.lastChar(session.current))) {
            return new Turn(SessionStatus.WRONG_CHAR, session);
        }
        if (session.used.contains(idiom)) {
            return new Turn(SessionStatus.DUPLICATE, session);
        }
        if (session.lastUserId != null && session.lastUserId == userId) {
            return new Turn(SessionStatus.SAME_USER, session);
        }

        session.used.add(idiom);
        session.current = idiom;
        session.lastUserId = userId;
        session.lastActive = System.currentTimeMillis();
        session.scores.merge(userId, 1, Integer::sum);
        return new Turn(SessionStatus.CORRECT, session);
    }

    private boolean expired(Session session) {
        return System.currentTimeMillis() - session.lastActive > IDLE_TIMEOUT_MS;
    }

    public enum SessionStatus {
        CORRECT,
        NOT_IDIOM,
        WRONG_CHAR,
        DUPLICATE,
        SAME_USER
    }

    public record Turn(SessionStatus status, Session session) {
    }

    public static final class Session {
        private final Set<String> used = new LinkedHashSet<>();
        private final Map<Long, Integer> scores = new LinkedHashMap<>();
        private final long startedAt = System.currentTimeMillis();
        private String current;
        private Long lastUserId;
        private long lastActive = System.currentTimeMillis();

        private Session(String first) {
            this.current = first;
            this.used.add(first);
            this.lastActive = System.currentTimeMillis();
        }

        public String current() {
            return this.current;
        }

        public String nextChar() {
            return IdiomLibrary.lastChar(this.current);
        }

        public Map<Long, Integer> scores() {
            return Map.copyOf(this.scores);
        }

        public int totalAccepted() {
            return Math.max(0, this.used.size() - 1);
        }

        /** 接龙次数最多的用户（并列时全部返回）。 */
        public List<Long> winners() {
            List<Long> winners = new ArrayList<>();
            int best = this.scores.values().stream().max(Comparator.naturalOrder()).orElse(0);
            if (best <= 0) {
                return winners;
            }
            for (Map.Entry<Long, Integer> entry : this.scores.entrySet()) {
                if (entry.getValue() == best) {
                    winners.add(entry.getKey());
                }
            }
            return winners;
        }

        public long startedAt() {
            return this.startedAt;
        }
    }
}
