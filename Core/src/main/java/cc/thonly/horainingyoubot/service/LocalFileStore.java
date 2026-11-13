package cc.thonly.horainingyoubot.service;

import com.google.gson.Gson;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * 基于本地目录的文件存储。
 *
 * <p>{@link DataManagerImpl}（{@code data/}）与 {@link AssetsManagerImpl}（{@code assets/}）
 * 的公共实现，消除原先两份几乎完全重复的代码。</p>
 *
 * <p><b>安全修复</b>：所有路径都会先 {@code normalize()} 再校验是否仍位于根目录内，
 * 阻止 {@code ../../} 之类的路径穿越读取任意文件。原实现中只有 {@code save()} 做了校验，
 * {@code get()} / {@code getStream()} 可以直接读到根目录之外。</p>
 */
@Slf4j
public abstract class LocalFileStore {

    private static final Gson GSON = new Gson();

    private final Path root;

    protected LocalFileStore(String rootDir) {
        this.root = Path.of(rootDir).toAbsolutePath().normalize();
    }

    public Path root() {
        return this.root;
    }

    /**
     * 把相对路径解析为根目录内的绝对路径。
     *
     * @throws IllegalArgumentException 路径越出根目录
     */
    public Path resolve(String filePath) {
        if (filePath == null || filePath.isBlank()) {
            throw new IllegalArgumentException("路径不能为空");
        }
        Path target = this.root.resolve(filePath).normalize();
        if (!target.startsWith(this.root)) {
            throw new IllegalArgumentException("非法路径: " + filePath);
        }
        return target;
    }

    public List<String> getFileNames(String filePath) {
        Path dir = this.resolve(filePath);

        if (!Files.isDirectory(dir)) {
            return List.of();
        }

        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .toList();
        } catch (IOException e) {
            log.error("Failed to list files in {}", dir, e);
            return List.of();
        }
    }

    public byte[] get(String filePath) {
        Path path = this.resolve(filePath);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return Files.readAllBytes(path);
        } catch (IOException e) {
            log.error("Can't read file {}:", path, e);
            return null;
        }
    }

    public InputStream getStream(String filePath) {
        Path path = this.resolve(filePath);
        if (!Files.exists(path)) {
            return null;
        }
        try {
            return Files.newInputStream(path);
        } catch (IOException e) {
            log.error("Can't read file {}:", path, e);
            return null;
        }
    }

    public void save(String filePath, byte[] data) {
        Path path = this.resolve(filePath);
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.write(path, data);
        } catch (IOException e) {
            log.error("Can't save file {}:", path, e);
        }
    }

    public String getText(String filePath) {
        Path path = this.resolve(filePath);
        if (!Files.exists(path)) {
            return null;
        }

        try {
            return Files.readString(path);
        } catch (IOException e) {
            log.error("Can't read text {}:", path, e);
            return null;
        }
    }

    public void saveText(String filePath, String text) {
        this.save(filePath, text.getBytes(StandardCharsets.UTF_8));
    }

    public <T> T getJson(String filePath, Class<T> type) {
        String text = this.getText(filePath);
        if (text == null) {
            return null;
        }
        return GSON.fromJson(text, type);
    }

    public long size(String filePath) {
        try {
            return Files.size(this.resolve(filePath));
        } catch (IOException | IllegalArgumentException e) {
            return -1;
        }
    }

    public boolean delete(String filePath) {
        try {
            return Files.deleteIfExists(this.resolve(filePath));
        } catch (IOException | IllegalArgumentException e) {
            log.error("Can't delete file {}:", filePath, e);
            return false;
        }
    }

    public boolean exists(String filePath) {
        try {
            return Files.exists(this.resolve(filePath));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
