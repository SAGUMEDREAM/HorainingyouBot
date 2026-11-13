package cc.thonly.horainingyoubot.command;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandCooldownTest {

    @Test
    void firstCallAllowedAndSecondBlocked() {
        CommandCooldown cooldown = new CommandCooldown();
        CommandNode node = CommandNode.createRoot("b50").withCooldown(2);

        assertEquals(0, cooldown.tryAcquire(100L, node));
        int remaining = cooldown.tryAcquire(100L, node);

        assertTrue(remaining >= 1 && remaining <= 2, "第二次调用应返回剩余秒数");
    }

    @Test
    void differentUsersAreIndependent() {
        CommandCooldown cooldown = new CommandCooldown();
        CommandNode node = CommandNode.createRoot("b50").withCooldown(30);

        assertEquals(0, cooldown.tryAcquire(1L, node));
        assertEquals(0, cooldown.tryAcquire(2L, node));
        assertTrue(cooldown.tryAcquire(1L, node) > 0);
    }

    @Test
    void commandsWithoutCooldownAreNeverBlocked() {
        CommandCooldown cooldown = new CommandCooldown();
        CommandNode node = CommandNode.createRoot("ping");

        assertEquals(0, cooldown.tryAcquire(1L, node));
        assertEquals(0, cooldown.tryAcquire(1L, node));
    }
}
