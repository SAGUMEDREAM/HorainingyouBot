package cc.thonly.horainingyoubot.data.achievement;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AchievementTest {

    @Test
    void signStreakAchievements() {
        assertTrue(Achievement.FIRST_SIGN.matches(new AchievementContext(0, 1, 0, 0, 0, 0)));
        assertFalse(Achievement.FIRST_SIGN.matches(new AchievementContext(0, 0, 0, 0, 0, 0)));
        assertTrue(Achievement.STREAK_7.matches(new AchievementContext(0, 7, 0, 0, 0, 0)));
        assertFalse(Achievement.STREAK_7.matches(new AchievementContext(0, 6, 0, 0, 0, 0)));
    }

    @Test
    void balanceAchievements() {
        assertTrue(Achievement.RICH_1K.matches(new AchievementContext(1000, 0, 0, 0, 0, 0)));
        assertFalse(Achievement.RICH_10K.matches(new AchievementContext(9999.9, 0, 0, 0, 0, 0)));
        assertTrue(Achievement.RICH_100K.matches(new AchievementContext(100000, 0, 0, 0, 0, 0)));
    }

    @Test
    void collectionAchievements() {
        assertTrue(Achievement.COLLECT_10.matches(new AchievementContext(0, 0, 0, 0, 10, 0)));
        assertFalse(Achievement.COLLECT_30.matches(new AchievementContext(0, 0, 0, 0, 29, 0)));
        assertTrue(Achievement.IDIOM_10.matches(new AchievementContext(0, 0, 0, 0, 0, 10)));
    }

    @Test
    void lookupByKeyOrName() {
        assertTrue(Achievement.byKeyOrName("streak_7") == Achievement.STREAK_7);
        assertTrue(Achievement.byKeyOrName("七日不断") == Achievement.STREAK_7);
        assertTrue(Achievement.byKeyOrName("不存在") == null);
    }
}
