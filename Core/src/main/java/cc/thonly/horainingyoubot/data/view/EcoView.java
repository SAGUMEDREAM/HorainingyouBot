package cc.thonly.horainingyoubot.data.view;

import cc.thonly.horainingyoubot.data.PlayerDataKeys;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;

/**
 * 经济余额视图（跨插件共享）。
 *
 * <p>原先 EssentialBot 与 TouhouBot 各自维护一份完全相同的实现，
 * 改一处忘另一处就会产生语义分叉；现统一由 Core 提供。</p>
 */
public class EcoView {

    public static final String KEY_MONEY = PlayerDataKeys.MONEY;

    private final User user;
    private final CustomData data;

    public EcoView(User user, CustomData customData) {
        this.user = user;
        this.data = customData;
        this.initData();
    }

    private void initData() {
        if (!this.data.has(KEY_MONEY)) {
            this.data.put(KEY_MONEY, 0.0);
        }
    }

    public synchronized void addBalance(double value) {
        this.data.put(KEY_MONEY, this.getBalance() + value);
    }

    public synchronized void deductBalance(double value) {
        this.data.put(KEY_MONEY, this.getBalance() - value);
    }

    public synchronized boolean hasBalance(double value) {
        return this.getBalance() >= value;
    }

    public void setBalance(double value) {
        this.data.put(KEY_MONEY, value);
    }

    public double getBalance() {
        // 兼容旧数据：余额可能被 Jackson 反序列化成 Integer / BigDecimal
        Object value = this.data.getAny(KEY_MONEY);
        return value instanceof Number number ? number.doubleValue() : 0.0;
    }
}
