package cc.thonly.horainingyoubot.command.internal;

import cc.thonly.horainingyoubot.browser.MarkdownImage;
import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.*;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Command
public class CommandTree implements CommandEntrypoint {
    @Autowired
    Commands commands;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("tree")
                        .withArguments("#{command}")
                        .withExecutor((bot, event, args) -> {
                            String command = args.getString("command");
                            if (command == null) {
                                return;
                            }
                            Map<String, CommandNode> root2Node = this.commands.getRoot2NodeUnmodified();
                            String[] split = command.split(" ");
                            if (split.length == 0) {
                                return;
                            }
                            CommandNode node = root2Node.get(split[0]);
                            // 修复：命令不存在时 node 为 null，原实现直接调用 iterator() 会 NPE
                            if (node == null) {
                                MsgTool.reply(bot, event, ArrayMsgUtils.builder().text("找不到命令: " + split[0]).build());
                                return;
                            }
                            List<String> iterator = node.iterator();
                            List<String> output = new ArrayList<>();
                            output.add("# 命令树");
                            for (String s : iterator) {
                                output.add("* " + s);
                            }
//                            System.out.println(output);
                            MarkdownImage render = this.markdownImageFactory.render(MarkdownScene.HELP.apply(output));
                            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(render.get()).build());
                        })
        );
    }
}
