package cc.thonly.horainingyoubot.data.view;

import cc.thonly.horainingyoubot.data.CustomDataView;
import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.Group;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 群级功能开关视图。
 *
 * <p>关闭的功能以 key 列表形式存进 {@code Group.customData}，
 * 默认全部开启，只有显式关闭的才禁用。</p>
 */
public class GroupFeatureView implements CustomDataView<Group, GroupFeatureView> {

    public static final String KEY_DISABLED = "features.disabled";

    private final Group group;
    private final CustomData data;

    public GroupFeatureView(Group group, CustomData data) {
        this.group = group;
        this.data = data;
    }

    @Override
    public GroupFeatureView create(Group source, CustomData data) {
        return new GroupFeatureView(source, data);
    }

    public boolean isEnabled(@Nullable String feature) {
        if (feature == null || feature.isBlank()) {
            return true;
        }
        return !this.disabled().contains(feature);
    }

    public void setEnabled(String feature, boolean enabled) {
        if (feature == null || feature.isBlank()) {
            return;
        }
        Set<String> values = new LinkedHashSet<>(this.disabled());
        if (enabled) {
            values.remove(feature);
        } else {
            values.add(feature);
        }
        if (values.isEmpty()) {
            this.data.remove(KEY_DISABLED);
        } else {
            this.data.put(KEY_DISABLED, new ArrayList<>(values));
        }
    }

    public List<String> disabled() {
        Object value = this.data.getAny(KEY_DISABLED);
        if (value instanceof List<?> list) {
            List<String> result = new ArrayList<>(list.size());
            for (Object item : list) {
                if (item instanceof String text && !text.isBlank()) {
                    result.add(text);
                }
            }
            return result;
        }
        // 兼容旧数据 / 手工写入的逗号分隔字符串
        if (value instanceof String text && !text.isBlank()) {
            List<String> result = new ArrayList<>();
            for (String part : text.split(",")) {
                if (!part.isBlank()) {
                    result.add(part.trim());
                }
            }
            return result;
        }
        return List.of();
    }

    /** 静态快捷判断；group 为 null（私聊）时视为开启。 */
    public static boolean isEnabled(@Nullable Group group, @Nullable String feature) {
        if (group == null || feature == null || feature.isBlank()) {
            return true;
        }
        return new GroupFeatureView(group, group.getCustomData()).isEnabled(feature);
    }
}
