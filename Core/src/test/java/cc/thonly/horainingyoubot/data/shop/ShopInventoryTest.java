package cc.thonly.horainingyoubot.data.shop;

import cc.thonly.horainingyoubot.data.db.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopInventoryTest {

    @Test
    void addAndConsume() {
        User user = new User();
        user.setUserId(1L);

        assertEquals(0, ShopInventory.count(user, ShopInventory.SIGN_MAKEUP));
        ShopInventory.add(user, ShopInventory.SIGN_MAKEUP, 2);
        assertEquals(2, ShopInventory.count(user, ShopInventory.SIGN_MAKEUP));

        assertTrue(ShopInventory.consume(user, ShopInventory.SIGN_MAKEUP));
        assertEquals(1, ShopInventory.count(user, ShopInventory.SIGN_MAKEUP));
        assertTrue(ShopInventory.consume(user, ShopInventory.SIGN_MAKEUP));
        assertFalse(ShopInventory.consume(user, ShopInventory.SIGN_MAKEUP));
        assertEquals(0, ShopInventory.count(user, ShopInventory.SIGN_MAKEUP));
    }
}
