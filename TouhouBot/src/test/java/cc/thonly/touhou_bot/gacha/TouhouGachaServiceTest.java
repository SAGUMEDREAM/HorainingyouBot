package cc.thonly.touhou_bot.gacha;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TouhouGachaServiceTest {

    @Test
    void poolIsNotEmpty() {
        assertTrue(TouhouGachaService.totalCharacters() >= 30);
        for (TouhouGachaService.Rarity rarity : TouhouGachaService.Rarity.values()) {
            assertTrue(TouhouGachaService.pool().stream()
                    .anyMatch(character -> character.rarity() == rarity));
        }
    }

    @Test
    void tenDrawAlwaysHasAtLeastOneNonN() {
        for (int i = 0; i < 200; i++) {
            List<TouhouGachaService.Character> result = TouhouGachaService.drawTen();
            assertEquals(10, result.size());
            assertTrue(result.stream().anyMatch(
                    character -> character.rarity() != TouhouGachaService.Rarity.N));
        }
    }

    @Test
    void singleDrawReturnsPoolCharacter() {
        for (int i = 0; i < 100; i++) {
            TouhouGachaService.Character character = TouhouGachaService.draw();
            assertNotNull(TouhouGachaService.Character.byName(character.name()));
        }
    }
}
