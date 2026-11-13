package cc.thonly.horainingyoubot.core;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.command.internal.*;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

@Component
public class InternalCommands {
    @Autowired
    CommandAbout commandAbout;
    @Autowired
    CommandAchievements commandAchievements;
    @Autowired
    CommandAudit commandAudit;
    @Autowired
    CommandChatRank commandChatRank;
    @Autowired
    CommandCopyGroupMembers commandCopyGroupMembers;
    @Autowired
    CommandDailyTasks commandDailyTasks;
    @Autowired
    CommandDeop commandDeop;
    @Autowired
    CommandEula commandEula;
    @Autowired
    CommandEconomyHistory commandEconomyHistory;
    @Autowired
    CommandExecute commandExecute;
    @Autowired
    CommandGroup commandGroup;
    @Autowired
    CommandGroupFeature commandGroupFeature;
    @Autowired
    CommandHelp commandHelp;
    @Autowired
    CommandKick commandKick;
    @Autowired
    CommandLeaderboard commandLeaderboard;
    @Autowired
    CommandClaimTask commandClaimTask;
    @Autowired
    CommandMute commandMute;
    @Autowired
    CommandOp commandOp;
    @Autowired
    CommandOS commandOs;
    @Autowired
    CommandPlugins commandPlugins;
    @Autowired
    CommandReload commandReload;
    @Autowired
    CommandShop commandShop;
    @Autowired
    CommandTree commandTree;
    @Autowired
    CommandTransfer commandTransfer;
    @Autowired
    CommandUnmute commandUnmute;
    @Autowired
    CommandUseItem commandUseItem;
    @Autowired
    CommandUser commandUser;
    @Autowired
    CommandWholeMute commandWholeMute;

    public void accept(Commands commands) {
        commands.registerCommand(this.commandAbout);
        commands.registerCommand(this.commandAchievements);
        commands.registerCommand(this.commandAudit);
        commands.registerCommand(this.commandChatRank);
        commands.registerCommand(this.commandCopyGroupMembers);
        commands.registerCommand(this.commandDailyTasks);
        commands.registerCommand(this.commandDeop);
        commands.registerCommand(this.commandEula);
        commands.registerCommand(this.commandEconomyHistory);
        commands.registerCommand(this.commandExecute);
        commands.registerCommand(this.commandGroup);
        commands.registerCommand(this.commandGroupFeature);
        commands.registerCommand(this.commandHelp);
        commands.registerCommand(this.commandKick);
        commands.registerCommand(this.commandLeaderboard);
        commands.registerCommand(this.commandClaimTask);
        commands.registerCommand(this.commandMute);
        commands.registerCommand(this.commandOp);
        commands.registerCommand(this.commandOs);
        commands.registerCommand(this.commandPlugins);
        commands.registerCommand(this.commandReload);
        commands.registerCommand(this.commandShop);
        commands.registerCommand(this.commandTree);
        commands.registerCommand(this.commandTransfer);
        commands.registerCommand(this.commandUnmute);
        commands.registerCommand(this.commandUseItem);
        commands.registerCommand(this.commandUser);
        commands.registerCommand(this.commandWholeMute);

        // 内置管理命令的冷却，防止误触 / 刷接口
        commands.configureRoot("help", null, 2);
        commands.configureRoot("execute", null, 5);
        commands.configureRoot("group", null, 3);
        commands.configureRoot("user", null, 3);
        commands.configureRoot("plugin", null, 3);
        commands.configureRoot("reload-all", null, 5);
        commands.configureRoot("os", null, 5);
        commands.configureRoot("群功能", null, 3);
        commands.configureRoot("排行榜", GroupFeature.FUN.key(), 5);
        commands.configureRoot("发言排行", GroupFeature.FUN.key(), 5);
        commands.configureRoot("转账", GroupFeature.ECONOMY.key(), 3);
        commands.configureRoot("我的流水", GroupFeature.ECONOMY.key(), 3);
        commands.configureRoot("商店", GroupFeature.ECONOMY.key(), 3);
        commands.configureRoot("使用", GroupFeature.ECONOMY.key(), 2);
        commands.configureRoot("每日任务", GroupFeature.FUN.key(), 3);
        commands.configureRoot("领取", GroupFeature.FUN.key(), 3);
        commands.configureRoot("成就", GroupFeature.FUN.key(), 3);
    }
}
