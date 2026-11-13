package cc.thonly.horainingyoubot.plugin;

import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.core.SpringContextHolder;
import cc.thonly.horainingyoubot.event.internal.EventBusFactory;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AssignableTypeFilter;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * 插件管理器：负责插件的发现、加载、启停、卸载与安装。
 *
 * <h2>插件来源</h2>
 * <ul>
 *   <li><b>内置插件</b>：随主程序编译，通过类路径扫描自动发现所有 {@link BotPlugin} 实现类；</li>
 *   <li><b>外部插件</b>：放在 {@code plugins/} 目录下的 {@code *.jar}，jar 内需包含
 *       {@code plugin.json} 描述符，运行时即可安装/卸载。</li>
 * </ul>
 *
 * <h2>安装 / 卸载</h2>
 * <pre>
 * /plugin install             扫描 plugins/ 目录，安装尚未加载的 jar
 * /plugin install &lt;文件名&gt;   安装 plugins/ 下指定的 jar
 * /plugin uninstall &lt;id&gt;     卸载并删除插件 jar（内置插件不可删除）
 * /plugin enable|disable &lt;id&gt; 启用 / 停用（停用后其命令与监听不再生效，但保留实例）
 * /plugin reload &lt;id&gt;        重新加载
 * </pre>
 *
 * <h2>卸载时会自动回收</h2>
 * 该插件通过 {@link PluginContext} 注册的命令、事件监听、定时任务，以及类加载器。
 */
// 注意：Shiro 自带的 com.mikuac.shiro.core.PluginManager 也叫 pluginManager，
// 这里显式指定 Bean 名称避免扫描期冲突。
@Component("botPluginManager")
public class PluginManager {

    private static final Logger LOG = LoggerFactory.getLogger(PluginManager.class);
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** 外部插件目录。 */
    public static final Path PLUGIN_DIR = Path.of("./plugins");
    /** 插件私有数据目录。 */
    public static final Path PLUGIN_DATA_DIR = Path.of("./data/plugins");
    /** 启停状态持久化文件。 */
    private static final Path STATE_FILE = Path.of("./config/plugins.json");
    /** 内置插件显式清单（扫描失败时的兜底）。 */
    private static final Path BUILTIN_LIST_FILE = Path.of("./config/plugins.txt");
    /** 旧版插件清单，仅用于兼容迁移。 */
    private static final Path LEGACY_LIST_FILE = Path.of("./j-plugins.txt");

    private final Map<String, PluginContainer> plugins = new ConcurrentHashMap<>();
    private final Set<String> disabled = ConcurrentHashMap.newKeySet();

    @Autowired
    Commands commands;

    @Autowired
    PluginScheduler scheduler;

    private volatile boolean initialized;

    // ==================================================================
    // 初始化
    // ==================================================================

    /**
     * 初始化插件系统：安装归属门禁、恢复启停状态、发现并加载全部插件。
     *
     * <p>可重复调用（用于整体重载），内部会先卸载全部已加载插件。</p>
     */
    public synchronized void initialize() {
        EventBusFactory.setOwnerGate(this::isActiveOwner);
        this.loadState();
        if (this.initialized) {
            this.unloadAll();
        }
        this.plugins.clear();

        this.discoverBuiltin();
        this.discoverExternal();

        this.initialized = true;
        this.loadAll();
    }

    /** 卸载全部插件（不停用状态记录）。 */
    public synchronized void unloadAll() {
        for (PluginContainer container : new ArrayList<>(this.plugins.values())) {
            if (container.state() == PluginState.ENABLED || container.state() == PluginState.LOADED) {
                this.doUnload(container, false);
            }
        }
    }

    private void loadAll() {
        List<PluginContainer> ordered = this.resolveLoadOrder(new ArrayList<>(this.plugins.values()));
        for (PluginContainer container : ordered) {
            if (this.disabled.contains(container.id())) {
                LOG.info("插件 {} 处于停用状态，跳过加载", container.id());
                continue;
            }
            this.doLoad(container);
        }
        LOG.info("插件系统就绪：共 {} 个插件，启用 {} 个",
                this.plugins.size(), this.countEnabled());
    }

    // ==================================================================
    // 发现
    // ==================================================================

    private void discoverBuiltin() {
        Set<Class<?>> candidates = this.scanBuiltinClasses();
        for (Class<?> clazz : candidates) {
            try {
                BotPlugin instance = (BotPlugin) clazz.getDeclaredConstructor().newInstance();
                PluginDescriptor descriptor = instance.getDescriptor();
                String error = descriptor.validate();
                if (error != null) {
                    LOG.error("内置插件 {} 描述符非法：{}", clazz.getName(), error);
                    continue;
                }
                if (this.plugins.containsKey(descriptor.id())) {
                    LOG.warn("插件 id 冲突，跳过 {}（已存在 {}）", clazz.getName(), descriptor.id());
                    continue;
                }
                this.plugins.put(descriptor.id(), new PluginContainer(
                        descriptor, PluginContainer.Origin.BUILTIN, instance, null, null));
                LOG.debug("发现内置插件 {} ({})", descriptor.id(), clazz.getSimpleName());
            } catch (Throwable e) {
                LOG.error("无法实例化内置插件 {}", clazz.getName(), e);
            }
        }
    }

    private Set<Class<?>> scanBuiltinClasses() {
        Set<Class<?>> result = new LinkedHashSet<>();
        try {
            ClassPathScanningCandidateComponentProvider scanner =
                    new ClassPathScanningCandidateComponentProvider(false);
            scanner.addIncludeFilter(new AssignableTypeFilter(BotPlugin.class));
            Set<BeanDefinition> definitions = scanner.findCandidateComponents("cc.thonly");
            for (BeanDefinition definition : definitions) {
                String className = definition.getBeanClassName();
                if (className == null) {
                    continue;
                }
                try {
                    result.add(Class.forName(className, false, PluginManager.class.getClassLoader()));
                } catch (Throwable e) {
                    LOG.warn("无法加载内置插件类 {}", className, e);
                }
            }
        } catch (Throwable e) {
            LOG.warn("类路径扫描失败，回退到显式清单：{}", e.getMessage());
        }

        if (result.isEmpty()) {
            for (String className : this.readClassList()) {
                try {
                    Class<?> clazz = Class.forName(className);
                    if (BotPlugin.class.isAssignableFrom(clazz)) {
                        result.add(clazz);
                    } else {
                        LOG.warn("{} 未实现 BotPlugin，已跳过", className);
                    }
                } catch (Throwable e) {
                    LOG.warn("无法加载插件类 {}", className, e);
                }
            }
        }
        return result;
    }

    private List<String> readClassList() {
        List<String> lines = new ArrayList<>();
        for (Path file : List.of(BUILTIN_LIST_FILE, LEGACY_LIST_FILE)) {
            if (!Files.isRegularFile(file)) {
                continue;
            }
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    line = line.trim();
                    if (!line.isEmpty() && !line.startsWith("#")) {
                        lines.add(line);
                    }
                }
                if (!lines.isEmpty()) {
                    return lines;
                }
            } catch (IOException e) {
                LOG.warn("读取插件清单 {} 失败", file, e);
            }
        }
        return lines;
    }

    private void discoverExternal() {
        try {
            Files.createDirectories(PLUGIN_DIR);
        } catch (IOException e) {
            LOG.error("无法创建插件目录 {}", PLUGIN_DIR, e);
            return;
        }
        try (Stream<Path> stream = Files.list(PLUGIN_DIR)) {
            List<Path> jars = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".jar"))
                    .sorted()
                    .toList();
            for (Path jar : jars) {
                try {
                    this.registerExternalJar(jar);
                } catch (Throwable e) {
                    LOG.error("加载外部插件失败：{}", jar.getFileName(), e);
                }
            }
        } catch (IOException e) {
            LOG.error("扫描插件目录失败 {}", PLUGIN_DIR, e);
        }
    }

    private PluginContainer registerExternalJar(Path jar) throws Exception {
        PluginDescriptor descriptor = PluginDescriptor.readFromJar(jar);
        if (descriptor == null) {
            throw new PluginException("jar 内缺少 " + PluginDescriptor.DESCRIPTOR_FILE + "：" + jar.getFileName());
        }
        String error = descriptor.validate();
        if (error != null) {
            throw new PluginException("描述符非法：" + error);
        }
        if (this.plugins.containsKey(descriptor.id())) {
            throw new PluginException("插件 id 已存在：" + descriptor.id());
        }
        if (descriptor.main() == null || descriptor.main().isBlank()) {
            throw new PluginException("描述符缺少 main 字段：" + descriptor.id());
        }

        PluginClassLoader loader = new PluginClassLoader(
                descriptor.id(),
                new URL[]{jar.toUri().toURL()},
                PluginManager.class.getClassLoader());
        try {
            Class<?> mainClass = Class.forName(descriptor.main(), true, loader);
            if (!BotPlugin.class.isAssignableFrom(mainClass)) {
                throw new PluginException("main 类未实现 BotPlugin：" + descriptor.main());
            }
            BotPlugin instance = (BotPlugin) mainClass.getDeclaredConstructor().newInstance();
            PluginContainer container = new PluginContainer(
                    descriptor, PluginContainer.Origin.EXTERNAL, instance, loader, jar);
            this.plugins.put(descriptor.id(), container);
            LOG.info("发现外部插件 {} v{} ({})", descriptor.id(), descriptor.version(), jar.getFileName());
            return container;
        } catch (Throwable e) {
            try {
                loader.close();
            } catch (IOException ignored) {
                // 忽略关闭异常
            }
            throw e;
        }
    }

    // ==================================================================
    // 加载 / 卸载
    // ==================================================================

    private void doLoad(PluginContainer container) {
        if (container.state() == PluginState.ENABLED) {
            return;
        }
        String id = container.id();
        BotPlugin plugin = container.plugin();
        try {
            AutowireCapableBeanFactory factory = SpringContextHolder.getBeanFactory();
            factory.autowireBean(plugin);
            factory.initializeBean(plugin, "plugin:" + id);

            PluginContextImpl context = new PluginContextImpl(
                    container, this.commands, PLUGIN_DATA_DIR.resolve(id), this.scheduler);

            ResourceOwners.runAs(id, () -> {
                try {
                    plugin.onLoad(context);
                } catch (Exception e) {
                    throw new PluginException("onLoad 执行失败：" + e.getMessage(), e);
                }
            });

            container.markLoaded();
            if (!this.disabled.contains(id)) {
                plugin.onEnable();
                container.markEnabled();
            }
            LOG.info("已加载插件 {} v{} [{}]", id, container.descriptor().version(), container.origin());
        } catch (Throwable e) {
            this.cleanupResources(id);
            container.markFailed(e.getMessage());
            LOG.error("加载插件 {} 失败", id, e);
        }
    }

    private void doUnload(PluginContainer container, boolean removeEntry) {
        String id = container.id();
        try {
            BotPlugin plugin = container.plugin();
            try {
                plugin.onDisable();
            } catch (Throwable e) {
                LOG.warn("插件 {} 的 onDisable 执行异常", id, e);
            }
            try {
                plugin.onUnload();
            } catch (Throwable e) {
                LOG.warn("插件 {} 的 onUnload 执行异常", id, e);
            }
        } finally {
            container.cancelTasks();
            this.cleanupResources(id);
            try {
                SpringContextHolder.getBeanFactory().destroyBean(container.plugin());
            } catch (Throwable e) {
                LOG.debug("销毁插件 Bean 失败 {}", id, e);
            }
            if (container.classLoader() != null) {
                try {
                    container.classLoader().close();
                } catch (IOException e) {
                    LOG.warn("关闭插件类加载器失败 {}", id, e);
                }
            }
            container.markUnloaded();
            if (removeEntry) {
                this.plugins.remove(id);
            }
            LOG.info("已卸载插件 {}", id);
        }
    }

    private void cleanupResources(String owner) {
        int commands = this.commands.unregisterOwner(owner);
        int listeners = EventBusFactory.unregisterOwner(owner);
        if (commands > 0 || listeners > 0) {
            LOG.debug("回收插件 {} 的资源：命令 {} 条、监听 {} 个", owner, commands, listeners);
        }
    }

    // ==================================================================
    // 对外操作
    // ==================================================================

    /** 加载指定插件（幂等）。 */
    public boolean load(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        if (container.state() == PluginState.ENABLED || container.state() == PluginState.LOADED) {
            return true;
        }
        this.doLoad(container);
        return container.state() == PluginState.ENABLED || container.state() == PluginState.LOADED;
    }

    /** 卸载指定插件（保留 jar 与状态，可再次加载）。 */
    public boolean unload(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        if (container.state() == PluginState.UNLOADED) {
            return true;
        }
        this.doUnload(container, false);
        return true;
    }

    /** 启用插件。未加载时会先加载。 */
    public boolean enable(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        this.disabled.remove(id);
        this.saveState();

        if (container.state() == PluginState.UNLOADED) {
            // 已卸载的插件实例已被销毁，重新实例化后再加载
            return this.reload(id);
        }
        if (container.state() == PluginState.DISCOVERED || container.state() == PluginState.FAILED) {
            this.doLoad(container);
            return container.state() == PluginState.ENABLED;
        }
        if (container.state() == PluginState.LOADED) {
            try {
                container.plugin().onEnable();
                container.markEnabled();
                return true;
            } catch (Throwable e) {
                container.markFailed(e.getMessage());
                LOG.error("启用插件 {} 失败", id, e);
                return false;
            }
        }
        return true;
    }

    /** 停用插件：保留实例，但其命令与事件监听不再生效。 */
    public boolean disable(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        if (container.state() == PluginState.ENABLED) {
            try {
                container.plugin().onDisable();
            } catch (Throwable e) {
                LOG.warn("插件 {} 的 onDisable 执行异常", id, e);
            }
            container.markDisabled();
        }
        this.disabled.add(id);
        this.saveState();
        return true;
    }

    /** 重新加载插件：卸载后重新实例化并加载。 */
    public boolean reload(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        boolean wasDisabled = this.disabled.contains(id);
        Path jar = container.jarPath();
        PluginContainer.Origin origin = container.origin();
        Class<?> clazz = container.plugin().getClass();

        this.doUnload(container, true);

        try {
            PluginContainer rebuilt;
            if (origin == PluginContainer.Origin.EXTERNAL && jar != null) {
                rebuilt = this.registerExternalJar(jar);
            } else {
                BotPlugin instance = (BotPlugin) clazz.getDeclaredConstructor().newInstance();
                rebuilt = new PluginContainer(instance.getDescriptor(), origin, instance, null, null);
                this.plugins.put(rebuilt.id(), rebuilt);
            }
            if (wasDisabled) {
                this.disabled.add(rebuilt.id());
            }
            this.doLoad(rebuilt);
            return rebuilt.state() == PluginState.ENABLED;
        } catch (Throwable e) {
            LOG.error("重载插件 {} 失败", id, e);
            return false;
        }
    }

    /**
     * 卸载并移除插件。
     *
     * <p>外部插件会同时删除 jar；内置插件没有 jar 可删，等价于「卸载 + 持久停用」，
     * 重启后不会自动加载。</p>
     */
    public boolean uninstall(String id) {
        PluginContainer container = this.plugins.get(id);
        if (container == null) {
            return false;
        }
        if (container.origin() == PluginContainer.Origin.BUILTIN) {
            // 内置插件没有 jar 可删，保留注册项并置为「已卸载 + 持久停用」，
            // 之后仍可通过 /plugin enable 重新实例化加载。
            this.doUnload(container, false);
            this.disabled.add(id);
            this.saveState();
            LOG.info("内置插件 {} 已卸载并持久停用", id);
            return true;
        }
        Path jar = container.jarPath();
        this.doUnload(container, true);
        this.disabled.remove(id);
        this.saveState();
        return jar == null || this.deleteJar(jar);
    }

    private boolean deleteJar(Path jar) {
        try {
            Files.deleteIfExists(jar);
            return true;
        } catch (IOException e) {
            // Windows 下类加载器刚关闭时文件可能仍被占用，改名为 .removed 下次启动清理
            try {
                Files.move(jar, jar.resolveSibling(jar.getFileName() + ".removed"),
                        StandardCopyOption.REPLACE_EXISTING);
                LOG.warn("插件 jar 暂被占用，已重命名为 .removed，下次启动时删除");
                return true;
            } catch (IOException ex) {
                LOG.error("删除插件 jar 失败 {}", jar, ex);
                return false;
            }
        }
    }

    /** 扫描 {@code plugins/} 目录，安装尚未加载的 jar。 */
    public synchronized List<String> installPending() {
        List<String> installed = new ArrayList<>();
        try (Stream<Path> stream = Files.list(PLUGIN_DIR)) {
            List<Path> jars = stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase().endsWith(".jar"))
                    .sorted()
                    .toList();
            for (Path jar : jars) {
                PluginDescriptor descriptor;
                try {
                    descriptor = PluginDescriptor.readFromJar(jar);
                } catch (IOException e) {
                    LOG.error("读取插件描述符失败 {}", jar.getFileName(), e);
                    continue;
                }
                if (descriptor == null) {
                    LOG.warn("{} 缺少 {}，已跳过", jar.getFileName(), PluginDescriptor.DESCRIPTOR_FILE);
                    continue;
                }
                if (this.plugins.containsKey(descriptor.id())) {
                    continue;
                }
                try {
                    PluginContainer container = this.registerExternalJar(jar);
                    this.doLoad(container);
                    installed.add(descriptor.id());
                } catch (Throwable e) {
                    LOG.error("安装插件 {} 失败", jar.getFileName(), e);
                }
            }
        } catch (IOException e) {
            LOG.error("扫描插件目录失败 {}", PLUGIN_DIR, e);
        }
        return installed;
    }

    /** 从插件目录安装指定 jar。 */
    public boolean install(String jarFileName) {
        Path jar = PLUGIN_DIR.resolve(jarFileName).normalize();
        if (!jar.startsWith(PLUGIN_DIR.toAbsolutePath().normalize())
                && !jar.startsWith(PLUGIN_DIR.normalize())) {
            return false;
        }
        if (!Files.isRegularFile(jar)) {
            return false;
        }
        try {
            PluginContainer container = this.registerExternalJar(jar);
            this.doLoad(container);
            return container.state() == PluginState.ENABLED;
        } catch (Throwable e) {
            LOG.error("安装插件 {} 失败", jarFileName, e);
            return false;
        }
    }

    // ==================================================================
    // 查询
    // ==================================================================

    /** 全部插件（按 id 排序）。 */
    public List<PluginContainer> list() {
        List<PluginContainer> list = new ArrayList<>(this.plugins.values());
        list.sort(Comparator.comparing(PluginContainer::id));
        return list;
    }

    @Nullable
    public PluginContainer get(String id) {
        return this.plugins.get(id);
    }

    public boolean isDisabled(String id) {
        return this.disabled.contains(id);
    }

    public int countEnabled() {
        int count = 0;
        for (PluginContainer container : this.plugins.values()) {
            if (container.state() == PluginState.ENABLED) {
                count++;
            }
        }
        return count;
    }

    /**
     * 归属门禁：判断某归属者当前是否允许其命令 / 监听生效。
     *
     * <p>核心资源永远允许；插件资源仅在其状态为 {@code ENABLED} 时允许。</p>
     */
    public boolean isActiveOwner(@Nullable String owner) {
        if (owner == null || ResourceOwners.CORE.equals(owner)) {
            return true;
        }
        PluginContainer container = this.plugins.get(owner);
        return container != null && container.state().isActive();
    }

    /** 某个插件注册的命令数（含别名）。 */
    public int commandCount(String id) {
        return this.commands.countOwner(id);
    }

    /** 某个插件注册的监听数。 */
    public int listenerCount(String id) {
        return EventBusFactory.countOwner(id);
    }

    // ==================================================================
    // 依赖排序
    // ==================================================================

    private List<PluginContainer> resolveLoadOrder(List<PluginContainer> containers) {
        Map<String, PluginContainer> byId = new LinkedHashMap<>();
        for (PluginContainer container : containers) {
            byId.put(container.id(), container);
        }
        List<PluginContainer> ordered = new ArrayList<>();
        Set<String> visiting = new LinkedHashSet<>();
        Set<String> visited = new LinkedHashSet<>();
        for (PluginContainer container : containers) {
            this.visit(container, byId, visiting, visited, ordered);
        }
        return ordered;
    }

    private void visit(PluginContainer container,
                       Map<String, PluginContainer> byId,
                       Set<String> visiting,
                       Set<String> visited,
                       List<PluginContainer> ordered) {
        String id = container.id();
        if (visited.contains(id)) {
            return;
        }
        if (!visiting.add(id)) {
            LOG.warn("检测到插件循环依赖，已跳过：{}", id);
            return;
        }
        for (String dependency : container.descriptor().depends()) {
            PluginContainer dep = byId.get(dependency);
            if (dep == null) {
                LOG.warn("插件 {} 依赖的 {} 不存在", id, dependency);
                continue;
            }
            this.visit(dep, byId, visiting, visited, ordered);
        }
        visiting.remove(id);
        visited.add(id);
        ordered.add(container);
    }

    // ==================================================================
    // 状态持久化
    // ==================================================================

    private void loadState() {
        this.disabled.clear();
        if (!Files.isRegularFile(STATE_FILE)) {
            return;
        }
        try {
            String json = Files.readString(STATE_FILE, StandardCharsets.UTF_8);
            JsonElement root = JsonParser.parseString(json);
            if (!root.isJsonObject()) {
                return;
            }
            JsonElement list = root.getAsJsonObject().get("disabled");
            if (list != null && list.isJsonArray()) {
                JsonArray array = list.getAsJsonArray();
                for (JsonElement element : array) {
                    if (element != null && !element.isJsonNull()) {
                        this.disabled.add(element.getAsString());
                    }
                }
            }
        } catch (Exception e) {
            LOG.warn("读取插件状态文件失败，将使用默认状态", e);
        }
    }

    private void saveState() {
        JsonObject root = new JsonObject();
        JsonArray array = new JsonArray();
        this.disabled.stream().sorted().forEach(array::add);
        root.add("disabled", array);
        try {
            Files.createDirectories(STATE_FILE.getParent());
            Files.writeString(STATE_FILE, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.warn("保存插件状态失败", e);
        }
    }

    /** 测试辅助：清空所有插件。 */
    public void resetForTest() {
        this.unloadAll();
        this.plugins.clear();
        this.disabled.clear();
        this.initialized = false;
    }

    /** 是否存在指定 id 的插件。 */
    public boolean contains(String id) {
        return Objects.nonNull(this.plugins.get(id));
    }
}
