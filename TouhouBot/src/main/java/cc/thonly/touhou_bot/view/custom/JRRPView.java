package cc.thonly.touhou_bot.view.custom;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.util.TimeUtils;

import java.util.ArrayList;
import java.util.List;

public class JRRPView {
    public static final String KEY_DATE = "jrrp.date";
    public static final String KEY_FORTUNE = "jrrp.fortune";
    public static final String KEY_VALUE = "jrrp.value";
    public static final String KEY_TYPE = "jrrp.type";
    /** 已收集的御神签类型。 */
    public static final String KEY_COLLECTION = "jrrp.collection";

    private final User user;
    private final CustomData data;

    public JRRPView(User user, CustomData customData) {
        this.user = user;
        this.data = customData;
    }

    public boolean isToday() {
        String today = TimeUtils.today().toString();
        String stored = data.get(KEY_DATE, String.class);
        return today.equals(stored);
    }

    /** 兼容旧调用：只记录签文，不登记图鉴类型。 */
    public void setTodayResult(String fortune, int value) {
        this.setTodayResult(null, fortune, value);
    }

    public void setTodayResult(String type, String fortune, int value) {
        data.put(KEY_DATE, TimeUtils.today().toString());
        data.put(KEY_FORTUNE, fortune);
        data.put(KEY_VALUE, value);
        if (type != null && !type.isBlank()) {
            data.put(KEY_TYPE, type);
            List<String> collected = this.collectedTypes();
            if (!collected.contains(type)) {
                collected.add(type);
                data.put(KEY_COLLECTION, collected);
            }
        }
    }

    public String getFortune() {
        return data.get(KEY_FORTUNE, String.class);
    }

    public String getType() {
        return data.get(KEY_TYPE, String.class);
    }

    public int getValue() {
        Integer v = data.get(KEY_VALUE, Integer.class);
        return v == null ? 0 : v;
    }

    public boolean isCollected(String type) {
        return type != null && this.collectedTypes().contains(type);
    }

    public List<String> collectedTypes() {
        Object value = data.getAny(KEY_COLLECTION);
        List<String> result = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof String text && !text.isBlank()) {
                    result.add(text);
                }
            }
        } else if (value instanceof String text && !text.isBlank()) {
            for (String part : text.split(",")) {
                if (!part.isBlank()) {
                    result.add(part.trim());
                }
            }
        }
        return result;
    }

    public int collectionCount() {
        return this.collectedTypes().size();
    }
}
