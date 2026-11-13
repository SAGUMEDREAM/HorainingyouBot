package cc.thonly.touhou_bot.view.custom;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FaithViewTest {

    @Test
    void worshipIncrementsDailyCountAndStreak() {
        User user = new User();
        user.setUserId(1L);
        CustomData data = new CustomData();
        FaithView view = new FaithView(user, data);

        LocalDate today = TimeUtils.today();
        data.put(FaithView.KEY_DAILY_DATE, today.toString());
        data.put(FaithView.KEY_DAILY_COUNT, 3);
        data.put(FaithView.KEY_LAST_WORSHIP, today.minusDays(1).toString());
        data.put(FaithView.KEY_WORSHIP_STREAK, 2);

        int streak = view.recordWorship();

        assertEquals(3, streak);
        assertEquals(4, view.getDailyCount());
        assertEquals(6, view.dailyRemaining());
        assertEquals(3, view.getWorshipStreak());
    }

    @Test
    void newDayResetsDailyCount() {
        User user = new User();
        user.setUserId(2L);
        CustomData data = new CustomData();
        data.put(FaithView.KEY_DAILY_DATE, "2000-01-01");
        data.put(FaithView.KEY_DAILY_COUNT, 9);

        FaithView view = new FaithView(user, data);

        assertEquals(0, view.getDailyCount());
        assertEquals(FaithView.DAILY_LIMIT, view.dailyRemaining());
    }
}
