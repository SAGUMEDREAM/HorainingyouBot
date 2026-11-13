package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.service.WifeServiceImpl;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.dto.action.common.ActionList;
import com.mikuac.shiro.dto.action.response.GroupMemberInfoResp;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;
import java.util.Random;

@Command
public class CommandDailyWife implements CommandEntrypoint {
    private final Random random = new Random();

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    WifeServiceImpl wifeService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("抽老婆")
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            Long groupId = event.getGroupId();
                            if (groupId == null) {
                                MsgTool.reply(bot, event, "这里不是群聊哦");
                                return;
                            }
                            ActionList<GroupMemberInfoResp> memberInfoRespList = bot.getGroupMemberList(groupId, false);
                            if (memberInfoRespList.getRetCode() != 0) {
                                MsgTool.reply(bot, event, "抽老婆失败！");
                                return;
                            }
                            List<GroupMemberInfoResp> data = memberInfoRespList.getData();
                            if (data == null || data.isEmpty()) {
                                MsgTool.reply(bot, event, "获取群成员失败！");
                                return;
                            }

                            GroupMemberInfoResp result = null;
                            WifeServiceImpl.DrawOutcome outcome = null;
                            for (int attempt = 0; attempt < 8; attempt++) {
                                GroupMemberInfoResp candidate = data.get(this.random.nextInt(data.size()));
                                outcome = this.wifeService.draw(user, candidate.getUserId());
                                if (outcome.success() || outcome.duplicate()) {
                                    result = candidate;
                                    break;
                                }
                                if (outcome.limitReached()) {
                                    break;
                                }
                            }

                            if (outcome == null || result == null) {
                                MsgTool.reply(bot, event, "抽老婆失败！");
                                return;
                            }

                            if (outcome.duplicate()) {
                                MsgTool.reply(bot, event,
                                        "又抽到了 %s（%s）\n重复老婆已折算为 %d 円\n今日第 %d 次".formatted(
                                                displayName(result),
                                                result.getUserId(),
                                                outcome.reward(),
                                                outcome.todayCount()));
                                return;
                            }

                            if (!outcome.success()) {
                                MsgTool.reply(bot, event,
                                        "今天你抽太多了哦！可在 /商店 购买额外抽老婆券");
                                return;
                            }

                            ArrayMsgUtils builder = ArrayMsgUtils.builder()
                                    .at(event.getUserId())
                                    .text(" 你今天的群老婆是\n");
                            byte[] avatar = MsgTool.getImageFromUrl(
                                    MsgTool.getUserAvatar(result.getUserId()));
                            if (avatar != null) {
                                builder.img(avatar);
                            }
                            builder.text("\n亲爱的%s\n今日第 %d 次，图鉴共 %d 位"
                                    .formatted(displayName(result), outcome.todayCount(), outcome.total()));
                            if (outcome.extraUsed()) {
                                builder.text("\n（本次消耗了一张额外抽老婆券）");
                            }
                            MsgTool.reply(bot, event, builder.build());
                        })
        );
    }

    private static String displayName(GroupMemberInfoResp member) {
        String nickname = member.getNickname();
        return nickname == null || nickname.isBlank()
                ? String.valueOf(member.getUserId())
                : nickname;
    }
}
