package cc.thonly.otomad_helper.command;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.util.LinkedMessage;
import cc.thonly.horainingyoubot.util.MsgTool;
import lombok.extern.slf4j.Slf4j;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

@Slf4j
@Command
public class CommandCreateOtomad implements CommandEntrypoint {
    // 守护线程，避免插件卸载 / 应用退出时被静态线程池卡住
    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "otomad-worker");
        thread.setDaemon(true);
        return thread;
    });
    private static final boolean ENABLED = false;
    private static final AtomicBoolean WORKING = new AtomicBoolean(false);

    @Override
    public void registerCommand(Commands commands) {
        try {
            List<Path> objects = List.of(
                    Path.of("./temp"),
                    Path.of("./otm-temp"),
                    Path.of("./result")
            );
            for (Path path : objects) {
                if (!Files.exists(path)) {
                    Files.createDirectory(path);
                }
            }
        } catch (Exception e) {
            log.error("Error: ", e);
        }
        commands.registerCommand(
                CommandNode.createRoot("帮我做音mad")
                        .withAliasName("帮我做音MAD")
                        .withAliasName("帮我做音骂")
                        .withExecutor((bot, event, args) -> {
                            if (!ENABLED) {
                                MsgTool.reply(bot, event, "不！");
                                return;
                            }
                            if (!WORKING.compareAndSet(false, true)) {
                                MsgTool.reply(bot, event, "另一个创建工作在运行中，请等候完成后重试");
                                return;
                            }

                            EXECUTOR.submit(() -> {

                                LinkedMessage.start(bot, event, ctx -> {

                                    LinkedMessage.FileInfo midiFileInfo =
                                            LinkedMessage.getNextFile("midi", "sy.mid", bot, event, ctx);
                                    if (midiFileInfo == null || midiFileInfo.fileBytes == null) {
                                        WORKING.set(false);
                                        return;
                                    }

                                    LinkedMessage.FileInfo materialsFileInfo =
                                            LinkedMessage.getNextFile("音频或视频素材", "60.mp4", bot, event, ctx);
                                    if (materialsFileInfo == null || materialsFileInfo.fileBytes == null) {
                                        WORKING.set(false);
                                        return;
                                    }

                                    Path tempDir = Path.of("./temp");
                                    Path resultDir = Path.of("./result");

                                    try {

                                        if (!Files.exists(tempDir)) {
                                            Files.createDirectories(tempDir);
                                        }

                                        // 修复：原先用用户上传的文件名拼路径，存在路径穿越风险，
                                        // 且与下方 Python 脚本写死的 temp/sy.mid、temp/60.mp4 不一致。
                                        Path midiPath = tempDir.resolve("sy.mid");
                                        Path srcPath = tempDir.resolve("60.mp4");
                                        Path resultPath = resultDir.resolve("otm.mp4");

                                        Files.write(midiPath, midiFileInfo.fileBytes);
                                        Files.write(srcPath, materialsFileInfo.fileBytes);

                                        ProcessBuilder pb = new ProcessBuilder(
                                                "cmd", "/c",
                                                "python script/mel.py --src temp/60.mp4 --midi temp/sy.mid --out result/otm.mp4"
                                        );

                                        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
                                        pb.redirectErrorStream(true);

                                        Process process = pb.start();


                                        bot.sendMsg(event, "正在工作中...", false);

                                        int code = process.waitFor();

                                        if (code != 0) {
                                            bot.sendMsg(event,
                                                    "制作失败: Python脚本返回错误代码 " + code,
                                                    false);
                                            return;
                                        }

                                        if (!Files.exists(resultPath)) {
                                            bot.sendMsg(event,
                                                    "制作失败: 输出文件不存在",
                                                    false);
                                            return;
                                        }

                                        String fileName = resultPath.getFileName().toString();

                                        if (event.getGroupId() == null) {
                                            bot.uploadPrivateFile(
                                                    event.getUserId(),
                                                    resultPath.toAbsolutePath().toString(),
                                                    fileName
                                            );
                                        } else {
                                            bot.uploadGroupFile(
                                                    event.getGroupId(),
                                                    resultPath.toAbsolutePath().toString(),
                                                    fileName
                                            );
                                        }

                                        Files.deleteIfExists(midiPath);
                                        Files.deleteIfExists(srcPath);
                                        Files.deleteIfExists(resultPath);

                                    } catch (Exception e) {
                                        log.error("制作音MAD失败", e);
                                        MsgTool.reply(bot, event, "制作音MAD时发生错误");
                                    } finally {
                                        WORKING.set(false);
                                    }

                                }, (b, e) -> {
                                    // 超时 / 取消等异常路径也要释放占用，否则命令会永久卡住
                                    WORKING.set(false);
                                    log.warn("音MAD 创建会话异常结束", e);
                                });

                            });

                        })
        );
    }
}