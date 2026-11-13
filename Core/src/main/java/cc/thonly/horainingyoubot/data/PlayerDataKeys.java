package cc.thonly.horainingyoubot.data;

/**
 * 玩家扩展数据的公共 key。
 *
 * <p>各插件通过 CustomData 读写这些字段，Core 的统计 / 排行榜再按同一套 key 聚合，
 * 避免字符串散落在各处。</p>
 */
public final class PlayerDataKeys {

    /** 余额，Double。 */
    public static final String MONEY = "economic.money";
    /** 签到连续天数，Integer。 */
    public static final String SIGN_STREAK = "sign_system.streak";
    /** 信仰等级，Integer。 */
    public static final String FAITH_LEVEL = "faith.faith_level";
    /** 信仰值，Integer。 */
    public static final String FAITH_VALUE = "faith.faith_value";

    private PlayerDataKeys() {
    }
}
