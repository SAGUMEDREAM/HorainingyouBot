package cc.thonly.touhou_bot.gacha;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 东方角色抽卡规则。
 *
 * <p>基础概率：N 50%、R 35%、SR 12%、SSR 3%；
 * 十连若全部为 N，则把最后一位替换为 R（至少保底一个 R）。</p>
 */
public final class TouhouGachaService {

    public static final int SINGLE_COST = 100;
    public static final int TEN_COST = 900;
    public static final int DUPLICATE_REFUND = 20;

    private static final List<Character> POOL = List.of(
            // SSR
            new Character("博丽灵梦", Rarity.SSR),
            new Character("雾雨魔理沙", Rarity.SSR),
            new Character("十六夜咲夜", Rarity.SSR),
            new Character("蕾米莉亚·斯卡蕾特", Rarity.SSR),
            new Character("芙兰朵露·斯卡蕾特", Rarity.SSR),
            // SR
            new Character("帕秋莉·诺蕾姬", Rarity.SR),
            new Character("魂魄妖梦", Rarity.SR),
            new Character("西行寺幽幽子", Rarity.SR),
            new Character("八云紫", Rarity.SR),
            new Character("爱丽丝·玛格特罗伊德", Rarity.SR),
            new Character("射命丸文", Rarity.SR),
            new Character("东风谷早苗", Rarity.SR),
            new Character("古明地觉", Rarity.SR),
            new Character("古明地恋", Rarity.SR),
            new Character("蓬莱山辉夜", Rarity.SR),
            // R
            new Character("琪露诺", Rarity.R),
            new Character("红美铃", Rarity.R),
            new Character("小恶魔", Rarity.R),
            new Character("莉格露·奈特巴格", Rarity.R),
            new Character("米斯蒂娅·萝蕾拉", Rarity.R),
            new Character("上白泽慧音", Rarity.R),
            new Character("因幡帝", Rarity.R),
            new Character("铃仙·优昙华院·因幡", Rarity.R),
            new Character("八意永琳", Rarity.R),
            new Character("藤原妹红", Rarity.R),
            new Character("伊吹萃香", Rarity.R),
            new Character("星熊勇仪", Rarity.R),
            new Character("四季映姬·亚玛萨那度", Rarity.R),
            new Character("比那名居天子", Rarity.R),
            new Character("永江衣玖", Rarity.R),
            // N
            new Character("露米娅", Rarity.N),
            new Character("大妖精", Rarity.N),
            new Character("橙", Rarity.N),
            new Character("上海人形", Rarity.N),
            new Character("魂魄妖忌", Rarity.N),
            new Character("森近霖之助", Rarity.N),
            new Character("朱鹭子", Rarity.N),
            new Character("本居小铃", Rarity.N),
            new Character("稗田阿求", Rarity.N),
            new Character("梅蒂欣·梅兰可莉", Rarity.N)
    );

    private TouhouGachaService() {
    }

    public static int totalCharacters() {
        return POOL.size();
    }

    public static List<Character> pool() {
        return POOL;
    }

    /** 单抽。 */
    public static Character draw() {
        return drawWithRarity(rollRarity());
    }

    /** 十连，带至少一个 R 的保底。 */
    public static List<Character> drawTen() {
        List<Character> result = new ArrayList<>(10);
        for (int i = 0; i < 10; i++) {
            result.add(draw());
        }
        boolean allN = result.stream().allMatch(character -> character.rarity() == Rarity.N);
        if (allN) {
            result.set(9, drawWithRarity(Rarity.R));
        }
        return result;
    }

    private static Rarity rollRarity() {
        double value = ThreadLocalRandom.current().nextDouble();
        if (value < 0.03) {
            return Rarity.SSR;
        }
        if (value < 0.15) {
            return Rarity.SR;
        }
        if (value < 0.50) {
            return Rarity.R;
        }
        return Rarity.N;
    }

    private static Character drawWithRarity(Rarity rarity) {
        List<Character> candidates = POOL.stream()
                .filter(character -> character.rarity() == rarity)
                .toList();
        return candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
    }

    public enum Rarity {
        N("N"),
        R("R"),
        SR("SR"),
        SSR("SSR");

        private final String label;

        Rarity(String label) {
            this.label = label;
        }

        public String label() {
            return this.label;
        }
    }

    public record Character(String name, Rarity rarity) {

        @Nullable
        public static Character byName(String name) {
            for (Character character : POOL) {
                if (character.name.equals(name)) {
                    return character;
                }
            }
            return null;
        }
    }
}
