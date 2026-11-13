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
    /** 当前佩戴的称号，String。 */
    public static final String TITLE = "achievement.title";
    /** 东方角色图鉴：角色名 -> 拥有数量。 */
    public static final String GACHA_COLLECTION = "touhou.gacha.collection";
    /** 东方抽卡累计次数，Integer。 */
    public static final String GACHA_TOTAL = "touhou.gacha.total";
    /** 成语接龙累计胜场，Integer。 */
    public static final String IDIOM_WINS = "idiom.wins";
    /** 已领取的连签里程碑（天数列表）。 */
    public static final String SIGN_MILESTONES = "sign_system.milestones";

    private PlayerDataKeys() {
    }
}
