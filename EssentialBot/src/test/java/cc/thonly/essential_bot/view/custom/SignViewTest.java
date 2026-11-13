package cc.thonly.essential_bot.view.custom;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SignViewTest {

    @Test
    void monthCountUsesStoredHistory() {
        User user = new User();
        user.setUserId(1L);
        CustomData data = new CustomData();
        data.put(SignView.KEY_HISTORY, List.of("2026-11-01", "2026-11-02", "2026-10-31", "bad-date"));

        SignView view = new SignView(user, data);

        assertEquals(2, view.monthSignedCount(YearMonth.of(2026, 11)));
        assertTrue(view.signedDateSet().contains(LocalDate.of(2026, 10, 31)));
    }

    @Test
    void signRecordsTodayAndIncrementsStreak() {
        User user = new User();
        user.setUserId(2L);
        CustomData data = new CustomData();
        data.put(SignView.KEY_TIMESTAMP, System.currentTimeMillis() - 86_400_000L);
        data.put(SignView.KEY_STREAK, 3);

        SignView view = new SignView(user, data);
        SignResult result = view.sign();

        assertFalse(result.alreadySigned);
        assertEquals(4, result.streak);
        assertTrue(view.signedDateSet().contains(TimeUtils.today()));
    }

    @Test
    void secondSignOnSameDayIsRejected() {
        User user = new User();
        user.setUserId(3L);
        CustomData data = new CustomData();
        data.put(SignView.KEY_TIMESTAMP, System.currentTimeMillis());

        SignView view = new SignView(user, data);
        assertTrue(view.sign().alreadySigned);
    }
}
