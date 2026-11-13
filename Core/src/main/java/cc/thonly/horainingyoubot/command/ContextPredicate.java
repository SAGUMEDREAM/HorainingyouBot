package cc.thonly.horainingyoubot.command;

import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import com.mikuac.shiro.core.Bot;

import java.util.Objects;

@FunctionalInterface
public interface ContextPredicate {
    /** 未声明上下文条件时的默认值：始终满足。 */
    ContextPredicate NONE = (bot, user, group) -> true;

    ContextPredicate BOT_OR_GROUP = (bot, user, group) ->
            (user != null && (user.hasPermissionLevel(2) || Objects.equals(user.getUserId(), bot.getSelfId()))) || (group != null && group.hasGroupPermission(bot, user));
    ContextPredicate BOT_ONLY = (bot, user, group) ->
            (user != null && (user.hasPermissionLevel(2) || Objects.equals(user.getUserId(), bot.getSelfId())));
    ContextPredicate GROUP_ONLY = (bot, user, group) ->
            (group != null && group.hasGroupPermission(bot, user));

    boolean test(Bot bot, User user, Group group);

    /**
     * 是否允许操作指定群。
     *
     * <p>与 {@link #BOT_OR_GROUP} 的区别：这里校验的是<b>目标群</b>。
     * 例如 A 群管理员执行 {@code /kick B群 ...} 时，不应因为他在 A 群是管理员就放行。</p>
     */
    static boolean canManageGroup(Bot bot, User user, Group group) {
        if (bot == null || user == null || group == null) {
            return false;
        }
        if (Objects.equals(user.getUserId(), bot.getSelfId())) {
            return true;
        }
        if (user.hasPermissionLevel(2)) {
            return true;
        }
        return group.hasGroupPermission(bot, user);
    }
}
