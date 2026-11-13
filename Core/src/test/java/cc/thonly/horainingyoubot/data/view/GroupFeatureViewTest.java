package cc.thonly.horainingyoubot.data.view;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.feature.GroupFeature;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupFeatureViewTest {

    @Test
    void featuresAreEnabledByDefault() {
        Group group = group();
        assertTrue(GroupFeatureView.isEnabled(group, GroupFeature.WIFE.key()));
    }

    @Test
    void disableAndEnableArePersistedInCustomData() {
        Group group = group();
        GroupFeatureView view = new GroupFeatureView(group, group.getCustomData());

        view.setEnabled(GroupFeature.WIFE.key(), false);
        assertFalse(view.isEnabled(GroupFeature.WIFE.key()));
        assertTrue(view.disabled().contains(GroupFeature.WIFE.key()));

        view.setEnabled(GroupFeature.WIFE.key(), true);
        assertTrue(view.isEnabled(GroupFeature.WIFE.key()));
        assertTrue(view.disabled().isEmpty());
    }

    @Test
    void privateChatIsAlwaysEnabled() {
        assertTrue(GroupFeatureView.isEnabled(null, GroupFeature.WIFE.key()));
    }

    @Test
    void featureCanBeResolvedByKeyOrChineseName() {
        assertEquals(GroupFeature.WIFE, GroupFeature.byKeyOrName("wife"));
        assertEquals(GroupFeature.WIFE, GroupFeature.byKeyOrName("抽老婆"));
        assertEquals(GroupFeature.MAIMAI, GroupFeature.byKeyOrName("MAIMAI"));
        assertEquals(null, GroupFeature.byKeyOrName("不存在"));
    }

    private static Group group() {
        return new Group(1L, false, new ArrayList<>(), new CustomData());
    }
}
