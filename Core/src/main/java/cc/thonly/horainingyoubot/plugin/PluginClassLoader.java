package cc.thonly.horainingyoubot.plugin;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;

/**
 * 插件专用类加载器。
 *
 * <p>采用「API 优先委托父加载器、其余类自己优先」的策略：</p>
 * <ul>
 *   <li>{@code java.*}、Spring、Shiro、日志、以及本项目的 {@code cc.thonly.horainingyoubot.*}
 *       API 一律交给父加载器，保证插件拿到的 {@code BotPlugin} / {@code CommandNode}
 *       与宿主是同一个 Class，不会出现 {@code ClassCastException}；</li>
 *   <li>插件自带的依赖（如自打包的第三方库）优先从插件 jar 内部加载，
 *       避免与宿主版本冲突，也支持同一库的不同版本共存。</li>
 * </ul>
 *
 * <p>卸载插件时必须 {@link #close()}，否则 jar 文件会被占用、无法删除。</p>
 */
public class PluginClassLoader extends URLClassLoader {

    static {
        registerAsParallelCapable();
    }

    /** 这些前缀的类必须由父加载器提供。 */
    private static final List<String> PARENT_FIRST_PREFIXES = List.of(
            "java.",
            "javax.",
            "jakarta.",
            "jdk.",
            "sun.",
            "com.sun.",
            "org.springframework.",
            "org.slf4j.",
            "ch.qos.logback.",
            "org.apache.commons.logging.",
            "com.mikuac.",
            "cc.thonly.horainingyoubot."
    );

    private final String pluginId;

    public PluginClassLoader(String pluginId, URL[] urls, ClassLoader parent) {
        super("plugin:" + pluginId, urls, parent);
        this.pluginId = pluginId;
    }

    public String pluginId() {
        return this.pluginId;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded == null) {
                if (isParentFirst(name)) {
                    loaded = super.loadClass(name, false);
                } else {
                    try {
                        loaded = findClass(name);
                    } catch (ClassNotFoundException ignored) {
                        // 插件内部没有，回退到父加载器（宿主提供的公共依赖）
                        loaded = super.loadClass(name, false);
                    }
                }
            }
            if (resolve) {
                resolveClass(loaded);
            }
            return loaded;
        }
    }

    private static boolean isParentFirst(String name) {
        for (String prefix : PARENT_FIRST_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void close() throws IOException {
        super.close();
    }
}
