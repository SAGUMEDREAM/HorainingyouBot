package cc.thonly.essential_bot.view.custom;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SignMilestoneTest {

    @Test
    void exactStreakTriggersMilestone() {
        assertNotNull(SignMilestone.at(7));
        assertEquals(SignMilestone.DAY_7, SignMilestone.at(7));
        assertNull(SignMilestone.at(8));
    }

    @Test
    void nextMilestone() {
        assertEquals(SignMilestone.DAY_7, SignMilestone.next(0));
        assertEquals(SignMilestone.DAY_30, SignMilestone.next(7));
        assertEquals(SignMilestone.DAY_100, SignMilestone.next(30));
        assertNull(SignMilestone.next(365));
    }
}
