package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.command.internal.CommandEula;
import cc.thonly.horainingyoubot.core.EveryEvents;
import cc.thonly.horainingyoubot.data.CommandResult;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.data.view.GroupFeatureView;
import cc.thonly.horainingyoubot.plugin.PluginManager;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

@SuppressWarnings("ALL")
@Service
@Slf4j
public class MessageHandlerImpl {
    @Autowired
    Commands commands;

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    EveryEvents everyEvents;

    @Autowired
    PluginManager pluginManager;

    @Autowired
    CommandCooldown commandCooldown;

    public CommandResult accept(Bot bot, @Nullable User user, @Nullable Group group, AnyMessageEvent event) {
        CommandSession commandSession = this.commands.parseForCommand(bot, event);
        if (commandSession == null) {
            return CommandResult.PASS;
        }
        CommandNode node = commandSession.node();
        CommandArgs arguments = commandSession.arguments();
        CommandExecutor executor = node.getExecutor();
        if (executor == null) {
            return CommandResult.PASS;
        }

        // 插件被停用 / 卸载后，其命令立即失效
        if (!this.pluginManager.isActiveOwner(node.getOwner())) {
            return CommandResult.PASS;
        }

        // 修复：原实现是「等级或 predicate 满足其一」，只挂 predicate 的管理命令会直接放行；
        // 现在由 CommandNode 统一判定，已声明的约束必须全部满足。
        if (!node.isPermitted(bot, user, group)) {
            return CommandResult.NO_PERMISSION;
        }

        // 修复：user 为 null 时原实现直接 user.hasAcceptedEula() 会抛 NPE
        if (user != null && !user.hasAcceptedEula() && !node.isEulaNoCheck()) {
            bot.sendMsg(event, ArrayMsgUtils.builder().reply(event.getMessageId()).text(String.join("", CommandEula.getText())).build(), false);
            return CommandResult.PASS;
        }

        // 群级功能开关：命令未显式标记时，按插件默认功能归属判断
        if (group != null) {
            String feature = node.getFeature() != null
                    ? node.getFeature()
                    : GroupFeature.defaultForOwner(node.getOwner());
            if (!GroupFeatureView.isEnabled(group, feature)) {
                bot.sendMsg(event, ArrayMsgUtils.builder()
                        .reply(event.getMessageId())
                        .text("本群已关闭「" + GroupFeature.displayNameOf(feature) + "」功能")
                        .build(), false);
                return CommandResult.SUCCESS;
            }
        }

        // 命令冷却：按「用户 + 命令路径」限流
        int cooldown = this.commandCooldown.tryAcquire(event.getUserId(), node);
        if (cooldown > 0) {
            bot.sendMsg(event, ArrayMsgUtils.builder()
                    .reply(event.getMessageId())
                    .text("命令冷却中，请 " + cooldown + " 秒后再试")
                    .build(), false);
            return CommandResult.SUCCESS;
        }

        try {
            executor.execute(bot, event, arguments);
        } catch (Exception e) {
            log.error("Error in handle command {}: ", event.getRawMessage(), e);
            // 修复：异常只写日志，用户端表现为「机器人没反应」；这里补一条兜底反馈
            try {
                bot.sendMsg(event, ArrayMsgUtils.builder()
                        .reply(event.getMessageId())
                        .text("命令执行失败，已记录日志")
                        .build(), false);
            } catch (Exception ignored) {
                // 发送失败时不再抛出，避免覆盖原始异常
            }
        }
        return CommandResult.SUCCESS;
    }

    public CommandResult acceptFake(Bot bot, @Nullable User user, GroupMessageEvent event) {
        CommandSession commandSession = this.commands.parseForCommand(bot, event);
        if (commandSession == null) {
            return CommandResult.PASS;
        }
        CommandNode node = commandSession.node();
        CommandArgs arguments = commandSession.arguments();
        CommandExecutor executor = node.getExecutor();
        if (executor == null) {
            return CommandResult.PASS;
        }
        try {
            executor.execute(bot, event, arguments);
        } catch (Exception e) {
            log.error("Error in handle fake command {}: ", event.getRawMessage(), e);
        }
        return CommandResult.SUCCESS;
    }
}
