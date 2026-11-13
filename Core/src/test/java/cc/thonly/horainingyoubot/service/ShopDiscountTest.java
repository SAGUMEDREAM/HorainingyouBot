package cc.thonly.horainingyoubot.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShopDiscountTest {

    @Test
    void faithLevelGivesCappedDiscount() {
        assertEquals(300, ShopService.priceWithDiscount(300, 0), 0.001);
        assertEquals(294, ShopService.priceWithDiscount(300, 1), 0.001);
        assertEquals(270, ShopService.priceWithDiscount(300, 5), 0.001);
        assertEquals(240, ShopService.priceWithDiscount(300, 10), 0.001);
        // 超过 10 级封顶 20%
        assertEquals(240, ShopService.priceWithDiscount(300, 20), 0.001);
    }
}
