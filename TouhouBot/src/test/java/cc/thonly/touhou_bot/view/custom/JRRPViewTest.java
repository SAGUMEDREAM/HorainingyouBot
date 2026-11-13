package cc.thonly.touhou_bot.view.custom;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JRRPViewTest {

    @Test
    void collectionTracksDistinctTypes() {
        User user = new User();
        user.setUserId(1L);
        JRRPView view = new JRRPView(user, new CustomData());

        assertFalse(view.isCollected("大吉"));
        view.setTodayResult("大吉", "签文 A", 100);
        assertTrue(view.isCollected("大吉"));
        assertEquals(1, view.collectionCount());

        view.setTodayResult("大吉", "签文 B", 120);
        assertEquals(1, view.collectionCount(), "重复类型不应重复计数");

        view.setTodayResult("凶", "签文 C", 20);
        assertEquals(2, view.collectionCount());
    }
}
