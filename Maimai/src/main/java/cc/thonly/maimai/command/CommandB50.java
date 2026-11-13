package cc.thonly.maimai.command;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.maimai.Maimai;
import io.lemonjuice.flan_mai_plugin.api.DivingFishB50Generator;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.annotation.Autowired;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Optional;

@Slf4j
@Command
public class CommandB50 implements CommandEntrypoint {
    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("b50")
                        .withArguments("#{user_id}")
                        .withExecutor((bot, event, args) -> {
                            // 修复：此前没有声明参数，@人 永远拿不到，只能查自己
                            Long userId = args.getUser("user_id")
                                    .map(User::getUserId)
                                    .orElseGet(event::getUserId);
                            MsgTool.reply(bot, event, "生成中，请稍后...");
                            try {
                                BufferedImage image = DivingFishB50Generator.generate(userId);
                                if (image == null) {
                                    MsgTool.reply(bot, event, "B50 生成失败：没有获取到成绩数据");
                                    return;
                                }
                                byte[] data = Maimai.image2Bytes(image, "png");
                                MsgTool.reply(bot, event, MsgTool.img(data));
                            } catch (Exception e) {
                                log.error("B50 生成失败，userId={}", userId, e);
                                MsgTool.reply(bot, event, "B50 生成失败：" + e.getMessage());
                            }
                        })
                        .up()
        );

    }



}