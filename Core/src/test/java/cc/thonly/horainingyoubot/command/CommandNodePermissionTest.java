package cc.thonly.horainingyoubot.command;

import cc.thonly.horainingyoubot.data.db.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 权限判定回归测试。
 *
 * <p>历史问题：默认 predicate 为「永远 false」，权限判定却用「等级或 predicate」的
 * 逻辑，导致只声明 predicate 的管理命令（kick / mute 等）对所有用户放行。</p>
 */
class CommandNodePermissionTest {

    @Test
    void defaultNodeAllowsEveryUser() {
        CommandNode node = CommandNode.createRoot("ping");
        assertTrue(node.isPermitted(null, user(0), null));
    }

    @Test
    void levelIsEnforcedWhenDeclared() {
        CommandNode node = CommandNode.createRoot("admin").withPermissionLevel(2);

        assertFalse(node.isPermitted(null, user(0), null));
        assertFalse(node.isPermitted(null, user(1), null));
        assertTrue(node.isPermitted(null, user(2), null));
    }

    @Test
    void predicateIsEnforcedWhenDeclared() {
        CommandNode node = CommandNode.createRoot("kick")
                .withPredicate((bot, user, group) -> user.hasPermissionLevel(2));

        assertFalse(node.isPermitted(null, user(0), null));
        assertTrue(node.isPermitted(null, user(2), null));
    }

    @Test
    void levelAndPredicateMustBothPass() {
        CommandNode node = CommandNode.createRoot("both")
                .withPermissionLevel(2)
                .withPredicate((bot, user, group) -> false);

        assertFalse(node.isPermitted(null, user(3), null), "predicate 不满足时不能放行");
    }

    @Test
    void nullUserIsRejectedWhenLevelDeclared() {
        CommandNode node = CommandNode.createRoot("admin").withPermissionLevel(1);
        assertFalse(node.isPermitted(null, null, null));
    }

    private static User user(int level) {
        User user = new User();
        user.setPermissionLevel(level);
        return user;
    }
}
