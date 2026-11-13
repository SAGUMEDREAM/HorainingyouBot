package cc.thonly.horainingyoubot.plugin;

/**
 * 插件状态机。
 *
 * <pre>
 * DISCOVERED ──load──▶ LOADED ──enable──▶ ENABLED
 *                          ▲                  │
 *                          └──── disable ─────┘
 * 任意状态 ──unload──▶ UNLOADED
 * 任意状态 ──失败──▶ FAILED
 * </pre>
 */
public enum PluginState {
    /** 已发现但尚未加载。 */
    DISCOVERED("已发现"),
    /** 已加载（命令/监听已注册），但处于禁用状态。 */
    LOADED("已加载"),
    /** 运行中。 */
    ENABLED("已启用"),
    /** 已卸载。 */
    UNLOADED("已卸载"),
    /** 加载或运行出错。 */
    FAILED("异常");

    private final String displayName;

    PluginState(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isActive() {
        return this == ENABLED;
    }

    public boolean isLoadable() {
        return this == DISCOVERED || this == UNLOADED || this == FAILED;
    }
}
