package cc.thonly.otomad_helper;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import cc.thonly.horainingyoubot.plugin.BotPlugin;
import cc.thonly.horainingyoubot.plugin.PluginContext;
import cc.thonly.otomad_helper.command.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.*;
import java.nio.file.Files;

@Slf4j
@SuppressWarnings({"SpringJavaInjectionPointsAutowiringInspection", "ResultOfMethodCallIgnored"})
public class OtomadHelper implements BotPlugin {
    private static final String[] DEPENDENCIES = {
            "numpy",
            "scipy",
            "soundfile",
            "pyworld",
            "mido",
            "cffi"
    };

    @Autowired
    Commands commands;

    boolean hasPython = false;

    @Override
    public void onLoad(PluginContext context) {
        this.hasPython = this.checkPython();
        Thread.startVirtualThread(this::checkPythonDep);
        this.ifNotExistRelease("./static/script/BpmDetector.py", "./script/BpmDetector.py");
        this.ifNotExistRelease("./static/script/PitchCorrection4Mirai.py", "./script/PitchCorrection4Mirai.py");
        this.ifNotExistRelease("./static/script/mel.py", "./script/mel.py");
        this.registerCommands(context);
    }

    public void registerCommands(PluginContext context) {
        this.commands.registerCommand(context.create(CommandRandomTutorial.class));
        this.commands.registerCommand(context.create(CommandMidiShow.class));
        this.commands.registerCommand(context.create(CommandOtmWiki.class));
        this.commands.registerCommand(context.create(CommandBilibili.class));
        this.commands.registerCommand(context.create(CommandCrystalBall.class));
        this.commands.registerCommand(context.create(CommandSpherization.class));
        this.commands.registerCommand(context.create(CommandDespherization.class));
        this.commands.registerCommand(context.create(CommandIMSoHappy.class));
        if (this.hasPython) {
            this.commands.registerCommand(context.create(CommandNewtone.class));
            this.commands.registerCommand(context.create(CommandBpmDetector.class));
            this.commands.registerCommand(context.create(CommandCreateOtomad.class));
        }
        this.configureFeatures();
    }

    private void configureFeatures() {
        this.commands.configureRoot("测bpm", GroupFeature.OTOMAD.key(), 20);
        this.commands.configureRoot("帮我修音", GroupFeature.OTOMAD.key(), 30);
        this.commands.configureRoot("帮我做音mad", GroupFeature.OTOMAD.key(), 10);
        this.commands.configureRoot("midi搜索", GroupFeature.OTOMAD.key(), 3);
        this.commands.configureRoot("b站解析", GroupFeature.OTOMAD.key(), 10);
        this.commands.configureRoot("水晶球", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("球面化", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("逆球面化", GroupFeature.IMAGE.key(), 5);
        this.commands.configureRoot("我巨爽", GroupFeature.IMAGE.key(), 5);
    }

    boolean checkPython() {
        try {
            Process process = new ProcessBuilder("python", "--version")
                    .redirectErrorStream(true)
                    .start();
            BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String version = reader.readLine();
            process.waitFor();
            if (version != null && version.startsWith("Python")) {
                log.info("Python detected: {}", version);
                return true;
            }
        } catch (IOException | InterruptedException e) {
            try {
                Process process = new ProcessBuilder("python3", "--version")
                        .redirectErrorStream(true)
                        .start();
                BufferedReader reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
                String version = reader.readLine();
                process.waitFor();
                if (version != null && version.startsWith("Python")) {
                    log.info("Python3 detected: {}", version);
                    return true;
                }
            } catch (IOException | InterruptedException ex) {
                // ignore
            }
        }
        log.warn("Python not detected. Please install Python first.");
        return false;
    }

    @SuppressWarnings("StatementWithEmptyBody")
    void checkPythonDep() {
        String pythonCmd = "python";
        if (!this.checkPython()) {
            log.warn("Python not found, skipping dependency check.");
            return;
        }

        for (String dep : DEPENDENCIES) {
            try {
                Process showProc = new ProcessBuilder(pythonCmd, "-m", "pip", "show", dep)
                        .redirectErrorStream(true)
                        .start();

                // Consume output to avoid pipe blocking
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(showProc.getInputStream()))) {
                    while (reader.readLine() != null) {
                        // discard output
                    }
                }

                int code = showProc.waitFor();
                if (code != 0) {
                    log.info("Dependency {} not found. Installing...", dep);
                    Process installProc = new ProcessBuilder(pythonCmd, "-m", "pip", "install", dep)
                            .inheritIO()
                            .start();
                    installProc.waitFor();
                    log.info("Dependency {} installed successfully.", dep);
                } else {
                    log.info("Dependency {} is already installed.", dep);
                }
            } catch (IOException | InterruptedException e) {
                log.error("Failed to install dependency {}: {}", dep, e.getMessage());
            }
        }
    }

    public static boolean isAudioBytes(byte[] bytes) {
        if (bytes == null || bytes.length < 4) return false;

        // WAV 文件头 "RIFF"
        if (bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F') return true;

        // MP3 文件头 0xFF 0xFB 或 0xFF 0xF3
        if ((bytes[0] & 0xFF) == 0xFF && ((bytes[1] & 0xE0) == 0xE0)) return true;

        // OGG 文件头 "OggS"
        if (bytes[0] == 'O' && bytes[1] == 'g' && bytes[2] == 'g' && bytes[3] == 'S') return true;

        // FLAC 文件头 "fLaC"
        //noinspection RedundantIfStatement
        if (bytes[0] == 'f' && bytes[1] == 'L' && bytes[2] == 'a' && bytes[3] == 'C') return true;

        return false;
    }

    public static boolean isAudioFile(File file) {
        try {
            String mimeType = Files.probeContentType(file.toPath());
            return mimeType != null && mimeType.startsWith("audio");
        } catch (IOException e) {
            return false;
        }
    }

    public void ifNotExistRelease(String resourcePath, String outputPath) {
        try {
            File outFile = new File(outputPath);
            if (outFile.exists()) return;

            // 规范化资源路径：去掉 ./ 前缀并统一补上 /，否则 jar 内 /./static/... 找不到
            String normalized = resourcePath.replace('\\', '/');
            if (normalized.startsWith("./")) {
                normalized = normalized.substring(2);
            }
            if (!normalized.startsWith("/")) {
                normalized = "/" + normalized;
            }

            InputStream resourceAsStream = OtomadHelper.class.getResourceAsStream(normalized);
            if (resourceAsStream == null) {
                throw new FileNotFoundException("Resource not found: " + resourcePath);
            }

            File parentDir = outFile.getParentFile();
            if (parentDir != null && !parentDir.exists()) parentDir.mkdirs();

            try (OutputStream os = new FileOutputStream(outFile)) {
                byte[] buffer = new byte[8192];
                int len;
                while ((len = resourceAsStream.read(buffer)) != -1) {
                    os.write(buffer, 0, len);
                }
            }

            resourceAsStream.close();

        } catch (Exception e) {
            log.error("Error:", e);
            throw new RuntimeException("Failed to release resource " + resourcePath + " to " + outputPath, e);
        }
    }

    @Override
    public String getName() {
        return "音MAD 助手";
    }

    @Override
    public String getDescription() {
        return "音MAD 制作相关的转换、扒谱与工具链";
    }

    @Override
    public String getId() {
        return "otomad_helper";
    }
}
