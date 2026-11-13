package cc.thonly.horainingyoubot.plugin;

/**
 * 资源归属标记。
 *
 * <p>框架需要知道「某条命令 / 某个事件监听是谁注册的」，才能在卸载插件时精确回收。
 * 这里用一个线程上下文的归属栈实现：插件 {@code onLoad} 执行期间，
 * 所有经 {@code Commands.registerCommand} / {@code EventKey.register} 注册的资源
 * 都会自动归属到该插件，插件作者无需显式传参。</p>
 */
public final class ResourceOwners {

    /** 核心内置资源的归属标识。 */
    public static final String CORE = "core";

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private ResourceOwners() {
    }

    /** 当前线程的归属标识，未设置时视为核心。 */
    public static String current() {
        String owner = CURRENT.get();
        return owner == null ? CORE : owner;
    }

    /** 进入某个归属域。 */
    public static void push(String owner) {
        CURRENT.set(owner == null ? CORE : owner);
    }

    /** 退出归属域。 */
    public static void pop() {
        CURRENT.remove();
    }

    /** 在指定归属域内执行，结束后自动恢复。 */
    public static void runAs(String owner, Runnable action) {
        String previous = CURRENT.get();
        push(owner);
        try {
            action.run();
        } finally {
            if (previous == null) {
                pop();
            } else {
                push(previous);
            }
        }
    }
}
