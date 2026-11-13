package cc.thonly.horainingyoubot.data.achievement;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;

import java.util.Map;

/**
 * 成就判定上下文。
 *
 * <p>只暴露成就条件需要的只读数值，避免成就是直接依赖各插件的内部实现。</p>
 */
public record AchievementContext(
        double balance,
        int signStreak,
        int faithLevel,
        int gachaTotal,
        int collectionSize,
        int idiomWins
) {

    public static AchievementContext of(User user) {
        if (user == null) {
            return new AchievementContext(0, 0, 0, 0, 0, 0);
        }
        CustomData data = user.getCustomData();
        return new AchievementContext(
                number(data.getAny(PlayerDataKeys.MONEY)).doubleValue(),
                number(data.getAny(PlayerDataKeys.SIGN_STREAK)).intValue(),
                number(data.getAny(PlayerDataKeys.FAITH_LEVEL)).intValue(),
                number(data.getAny(PlayerDataKeys.GACHA_TOTAL)).intValue(),
                collectionSize(data.getAny(PlayerDataKeys.GACHA_COLLECTION)),
                number(data.getAny(PlayerDataKeys.IDIOM_WINS)).intValue()
        );
    }

    private static Number number(Object value) {
        return value instanceof Number n ? n : 0;
    }

    private static int collectionSize(Object value) {
        if (value instanceof Map<?, ?> map) {
            return map.size();
        }
        return 0;
    }
}
