package cc.thonly.horainingyoubot.data.task;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DailyTaskViewTest {

    @Test
    void progressAndClaimFlow() {
        User user = new User();
        user.setUserId(1L);
        DailyTaskView view = new DailyTaskView(user, new CustomData());

        assertFalse(view.isComplete(DailyTask.SIGN));
        view.increment(DailyTask.SIGN);
        assertTrue(view.isComplete(DailyTask.SIGN));
        assertFalse(view.isClaimed(DailyTask.SIGN));

        assertTrue(view.markClaimed(DailyTask.SIGN));
        assertTrue(view.isClaimed(DailyTask.SIGN));
        assertFalse(view.markClaimed(DailyTask.SIGN));
    }

    @Test
    void resetsOnNewDay() {
        User user = new User();
        user.setUserId(2L);
        CustomData data = new CustomData();
        data.put(DailyTaskView.KEY_DATE, "2000-01-01");
        data.put("tasks.progress.sign", 5);
        data.put(DailyTaskView.KEY_CLAIMED, List.of(DailyTask.SIGN.key()));

        DailyTaskView view = new DailyTaskView(user, data);

        assertEquals(0, view.progress(DailyTask.SIGN));
        assertFalse(view.isClaimed(DailyTask.SIGN));
    }
}
