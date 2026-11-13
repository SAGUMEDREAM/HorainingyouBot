package cc.thonly.horainingyoubot.data.shop;

/**
 * 商店商品定义。
 *
 * @param id          唯一 id，也是背包中的道具 key
 * @param name        展示名称
 * @param description 说明
 * @param price       价格（円）
 * @param type        商品类型，目前仅用于展示
 */
public record ShopItem(String id, String name, String description, double price, String type) {
}
