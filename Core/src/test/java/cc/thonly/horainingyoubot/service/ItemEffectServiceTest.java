package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.shop.ShopInventory;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ItemEffectServiceTest {

    private final ItemEffectService service = new ItemEffectService();

    @Test
    void notOwnedReturnsNotOwned() {
        User user = new User();
        user.setUserId(1L);
        assertEquals(ItemEffectService.Status.NOT_OWNED,
                this.service.use(user, ShopInventory.SIGN_DOUBLE).status());
    }

    @Test
    void passiveItemIsNotConsumed() {
        User user = new User();
        user.setUserId(1L);
        ShopInventory.add(user, ShopInventory.SIGN_DOUBLE, 1);

        assertEquals(ItemEffectService.Status.PASSIVE,
                this.service.use(user, ShopInventory.SIGN_DOUBLE).status());
        assertEquals(1, ShopInventory.count(user, ShopInventory.SIGN_DOUBLE));
    }

    @Test
    void titleCardEquipsTitleAndConsumesItem() {
        User user = new User();
        user.setUserId(1L);
        ShopInventory.add(user, ShopInventory.TITLE_CYBER_RICH, 1);

        assertEquals(ItemEffectService.Status.USED,
                this.service.use(user, ShopInventory.TITLE_CYBER_RICH).status());
        assertEquals("赛博富婆", user.getCustomData().get(PlayerDataKeys.TITLE, String.class));
        assertEquals(0, ShopInventory.count(user, ShopInventory.TITLE_CYBER_RICH));
    }

    @Test
    void unknownItemHasNoEffect() {
        User user = new User();
        user.setUserId(1L);
        assertEquals(ItemEffectService.Status.NO_EFFECT,
                this.service.use(user, "not_exists").status());
    }
}
