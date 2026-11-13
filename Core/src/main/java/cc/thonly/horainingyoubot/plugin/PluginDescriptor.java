package cc.thonly.horainingyoubot.plugin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * 插件描述符。
 *
 * <p>内置插件通过 {@link BotPlugin#getDescriptor()} 直接构造；
 * 外部 jar 插件通过 jar 内的 {@code plugin.json} 解析：</p>
 *
 * <pre>{@code
 * {
 *   "id": "example_plugin",
 *   "name": "示例插件",
 *   "version": "1.0.0",
 *   "main": "com.example.ExamplePlugin",
 *   "description": "一句话描述",
 *   "authors": ["someone"],
 *   "depends": [],
 *   "apiVersion": 1
 * }
 * }</pre>
 *
 * @param id          全局唯一标识，只允许小写字母、数字、下划线、中划线
 * @param name        展示名称
 * @param version     插件版本
 * @param main        主类全限定名（内置插件可为空）
 * @param description 描述
 * @param authors     作者列表
 * @param depends     依赖的其它插件 id
 * @param apiVersion  依赖的插件 API 版本
 */
public record PluginDescriptor(
        String id,
        String name,
        String version,
        @Nullable String main,
        String description,
        List<String> authors,
        List<String> depends,
        int apiVersion
) {

    /** 当前插件 API 版本，破坏性变更时递增。 */
    public static final int CURRENT_API_VERSION = 1;

    /** jar 内描述符文件名。 */
    public static final String DESCRIPTOR_FILE = "plugin.json";

    public PluginDescriptor {
        authors = authors == null ? List.of() : List.copyOf(authors);
        depends = depends == null ? List.of() : List.copyOf(depends);
        description = description == null ? "" : description;
        name = (name == null || name.isBlank()) ? id : name;
        version = (version == null || version.isBlank()) ? "0.0.0" : version;
        if (apiVersion <= 0) {
            apiVersion = CURRENT_API_VERSION;
        }
    }

    public static PluginDescriptor minimal(String id, String main) {
        return new PluginDescriptor(id, id, "0.0.0", main, "", List.of(), List.of(), CURRENT_API_VERSION);
    }

    /**
     * 校验描述符是否合法，返回错误信息；合法时返回 {@code null}。
     */
    @Nullable
    public String validate() {
        if (id == null || id.isBlank()) {
            return "插件 id 不能为空";
        }
        if (!id.matches("[a-z0-9][a-z0-9_-]{1,63}")) {
            return "插件 id 非法（需匹配 [a-z0-9][a-z0-9_-]{1,63}）: " + id;
        }
        if (apiVersion > CURRENT_API_VERSION) {
            return "插件要求 API 版本 " + apiVersion + "，当前仅支持 " + CURRENT_API_VERSION;
        }
        return null;
    }

    /**
     * 从 jar 中读取 {@code plugin.json}。
     *
     * @return 解析结果；jar 内不存在描述符时返回 {@code null}
     */
    @Nullable
    public static PluginDescriptor readFromJar(Path jarPath) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            JarEntry entry = jar.getJarEntry(DESCRIPTOR_FILE);
            if (entry == null) {
                return null;
            }
            try (InputStream in = jar.getInputStream(entry)) {
                String json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                return fromJson(json);
            }
        }
    }

    public static PluginDescriptor fromJson(String json) {
        JsonElement parsed = JsonParser.parseString(json);
        if (!parsed.isJsonObject()) {
            throw new IllegalArgumentException("plugin.json 根节点必须是对象");
        }
        JsonObject obj = parsed.getAsJsonObject();
        return new PluginDescriptor(
                optString(obj, "id"),
                optString(obj, "name"),
                optString(obj, "version"),
                optString(obj, "main"),
                optString(obj, "description"),
                stringList(obj.get("authors")),
                stringList(obj.get("depends")),
                optInt(obj, "apiVersion", CURRENT_API_VERSION)
        );
    }

    /** 读取磁盘上的描述符文件。 */
    public static PluginDescriptor readFromFile(Path file) throws IOException {
        return fromJson(Files.readString(file, StandardCharsets.UTF_8));
    }

    private static String optString(JsonObject obj, String key) {
        JsonElement e = obj.get(key);
        return (e == null || e.isJsonNull()) ? null : e.getAsString();
    }

    private static int optInt(JsonObject obj, String key, int def) {
        JsonElement e = obj.get(key);
        if (e == null || e.isJsonNull()) {
            return def;
        }
        try {
            return e.getAsInt();
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static List<String> stringList(JsonElement element) {
        if (element == null || element.isJsonNull()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement item : array) {
                if (item != null && !item.isJsonNull()) {
                    result.add(item.getAsString());
                }
            }
        } else {
            result.add(element.getAsString());
        }
        return result;
    }

    /** 用于持久化到状态文件的稳定键。 */
    public String stateKey() {
        return Objects.requireNonNullElse(id, "");
    }
}
