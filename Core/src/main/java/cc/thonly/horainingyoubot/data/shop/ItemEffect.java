package cc.thonly.horainingyoubot.data.shop;

import org.jspecify.annotations.Nullable;

/**
 * 道具效果注册表。
 *
 * <p>商品 id 与效果一一对应，{@link #kind()} 决定道具的使用方式：</p>
 * <ul>
 *   <li>{@link Kind#PASSIVE}：由对应玩法自动消耗，{@code /使用} 只给出提示；</li>
 *   <li>{@link Kind#CONSUME}：必须通过 {@code /使用 <道具>} 主动触发。</li>
 * </ul>
 */
public enum ItemEffect {

    SIGN_MAKEUP(ShopInventory.SIGN_MAKEUP, Kind.PASSIVE,
            "在签到月历中补签一天，发送 /补签 使用"),
    SIGN_DOUBLE(ShopInventory.SIGN_DOUBLE, Kind.PASSIVE,
            "下次签到时自动消耗，奖励翻倍"),
    WIFE_EXTRA(ShopInventory.WIFE_EXTRA, Kind.PASSIVE,
            "抽老婆次数用完后自动消耗，额外抽一次"),
    GACHA_TICKET(ShopInventory.GACHA_TICKET, Kind.PASSIVE,
            "东方角色抽卡时优先消耗，无需手动使用"),
    TITLE_CYBER_RICH(ShopInventory.TITLE_CYBER_RICH, Kind.CONSUME,
            "佩戴称号「赛博富婆」");

    private final String itemId;
    private final Kind kind;
    private final String hint;

    ItemEffect(String itemId, Kind kind, String hint) {
        this.itemId = itemId;
        this.kind = kind;
        this.hint = hint;
    }

    public String itemId() {
        return this.itemId;
    }

    public Kind kind() {
        return this.kind;
    }

    /** 效果说明，用于商店列表与 /使用 提示。 */
    public String hint() {
        return this.hint;
    }

    @Nullable
    public static ItemEffect byItemId(@Nullable String itemId) {
        if (itemId == null || itemId.isBlank()) {
            return null;
        }
        for (ItemEffect effect : values()) {
            if (effect.itemId.equalsIgnoreCase(itemId.trim())) {
                return effect;
            }
        }
        return null;
    }

    public enum Kind {
        /** 由玩法自动消耗。 */
        PASSIVE,
        /** 需要主动使用。 */
        CONSUME
    }
}
