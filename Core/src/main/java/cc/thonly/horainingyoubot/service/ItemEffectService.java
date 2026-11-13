package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ItemEffect;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import org.springframework.stereotype.Service;

/**
 * 道具效果执行器。
 *
 * <p>调用方需保证 {@code user} 处于写事务（{@code UserManagerImpl#updateOrCreateAndGet}）内，
 * 这样道具扣减与效果写入会一起保存。</p>
 */
@Service
public class ItemEffectService {

    public UseResult use(User user, String itemId) {
        if (user == null || itemId == null || itemId.isBlank()) {
            return UseResult.NO_EFFECT;
        }
        ItemEffect effect = ItemEffect.byItemId(itemId);
        if (effect == null) {
            return UseResult.NO_EFFECT;
        }
        if (ShopInventory.count(user, effect.itemId()) <= 0) {
            return UseResult.NOT_OWNED;
        }
        if (effect.kind() == ItemEffect.Kind.PASSIVE) {
            return new UseResult(Status.PASSIVE, effect.hint());
        }

        ShopInventory.consume(user, effect.itemId());
        return switch (effect) {
            case TITLE_CYBER_RICH -> {
                user.getCustomData().put(PlayerDataKeys.TITLE, "赛博富婆");
                yield new UseResult(Status.USED, "已佩戴称号「赛博富婆」");
            }
            default -> new UseResult(Status.USED, effect.hint());
        };
    }

    public enum Status {
        /** 主动使用成功。 */
        USED,
        /** 该道具由玩法自动消耗。 */
        PASSIVE,
        /** 背包里没有该道具。 */
        NOT_OWNED,
        /** 商品没有配置效果。 */
        NO_EFFECT
    }

    public record UseResult(Status status, String message) {
        static final UseResult NO_EFFECT = new UseResult(Status.NO_EFFECT, "这个道具没有可用的效果");
        static final UseResult NOT_OWNED = new UseResult(Status.NOT_OWNED, "背包里没有这个道具");
    }
}
