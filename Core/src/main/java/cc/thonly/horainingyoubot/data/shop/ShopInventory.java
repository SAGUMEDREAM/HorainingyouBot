package cc.thonly.horainingyoubot.data.shop;

import cc.thonly.horainingyoubot.data.db.User;

/**
 * 商店道具背包，存放在 {@code User.customData} 的扁平 key 中。
 */
public final class ShopInventory {

    public static final String SIGN_MAKEUP = "sign_makeup";
    public static final String SIGN_DOUBLE = "sign_double";
    public static final String WIFE_EXTRA = "wife_extra";
    /** 东方角色抽卡券，抽卡时优先消耗。 */
    public static final String GACHA_TICKET = "touhou_gacha_ticket";
    /** 称号卡：使用后佩戴「赛博富婆」称号。 */
    public static final String TITLE_CYBER_RICH = "title_cyber_rich";

    private static final String PREFIX = "shop.inventory.";

    private ShopInventory() {
    }

    public static int count(User user, String itemId) {
        if (user == null || itemId == null) {
            return 0;
        }
        Object value = user.getCustomData().getAny(key(itemId));
        return value instanceof Number number ? Math.max(0, number.intValue()) : 0;
    }

    public static void add(User user, String itemId, int amount) {
        if (user == null || itemId == null || amount == 0) {
            return;
        }
        int next = Math.max(0, count(user, itemId) + amount);
        user.getCustomData().put(key(itemId), next);
    }

    /** 消耗一个道具；数量不足返回 false 且不修改数据。 */
    public static boolean consume(User user, String itemId) {
        int current = count(user, itemId);
        if (current <= 0) {
            return false;
        }
        user.getCustomData().put(key(itemId), current - 1);
        return true;
    }

    private static String key(String itemId) {
        return PREFIX + itemId;
    }
}
