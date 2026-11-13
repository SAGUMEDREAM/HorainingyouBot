package cc.thonly.horainingyoubot.data.db;

import cc.thonly.horainingyoubot.converter.CustomDataConverter;
import cc.thonly.horainingyoubot.data.CustomDataView;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.common.ActionList;
import com.mikuac.shiro.dto.action.response.GroupMemberInfoResp;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.*;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Entity
@Table(name = "groups")
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@ToString
public class Group {
    @Id
    private Long groupId = -1L;
    private Boolean banned;
    private List<String> permissions = new ArrayList<>();

    @Convert(converter = CustomDataConverter.class)
    private CustomData customData = new CustomData();

    public <R> R getView(CustomDataView<Group,R> factory) {
        return factory.create(this, this.customData);
    }

    public void mute(Bot bot, User user) {
        if (!this.hasGroupPermission(bot)) {
            return;
        }
        bot.setGroupBan(this.groupId, user.getUserId(), 30 * 60);
    }

    public void unmute(Bot bot, User user) {
        if (!this.hasGroupPermission(bot)) {
            return;
        }
        bot.setGroupBan(this.groupId, user.getUserId(), 0);
    }

    public void mute(Bot bot, User user, int duration) {
        if (!this.hasGroupPermission(bot)) {
            return;
        }
        bot.setGroupBan(this.groupId, user.getUserId(), duration);
    }

    public void muteForWhole(Bot bot, boolean enabled) {
        if (!this.hasGroupPermission(bot)) {
            return;
        }
        bot.setGroupWholeBan(this.groupId, enabled);
    }

    public void kick(Bot bot, User user, boolean rejectAddRequest) {
        if (!this.hasGroupPermission(bot)) {
            return;
        }
        bot.setGroupKick(this.groupId, user.getUserId(), rejectAddRequest);
    }

    public void exitGroup(Bot bot) {
        bot.setGroupLeave(this.groupId, false);
    }

    public boolean hasPermission(String permissionName) {
        return this.permissions.contains(permissionName);
    }

    /** 修复：banned 可能为 null。 */
    public boolean isBanned() {
        return Boolean.TRUE.equals(this.banned);
    }

    /** 判断 Bot 自身在该群是否有管理权限。 */
    public boolean hasGroupPermission(Bot bot) {
        if (bot == null) {
            return false;
        }
        ActionData<GroupMemberInfoResp> groupMemberInfo = bot.getGroupMemberInfo(this.groupId, bot.getSelfId(), true);
        if (groupMemberInfo == null || groupMemberInfo.getData() == null) {
            return false;
        }
        String role = groupMemberInfo.getData().getRole();
        return role != null && (role.equalsIgnoreCase("admin") || role.equalsIgnoreCase("owner"));
    }

    public boolean hasMember(Bot bot, User user) {
        if (user == null) {
            return false;
        }
        ActionList<GroupMemberInfoResp> groupMemberList = bot.getGroupMemberList(this.groupId);
        if (groupMemberList == null) {
            return false;
        }
        List<GroupMemberInfoResp> data = groupMemberList.getData();
        for (GroupMemberInfoResp datum : data) {
            if (Objects.equals(datum.getUserId(), user.getUserId())) {
                return true;
            }
        }
        return false;
    }

    public boolean hasGroupPermission(Bot bot, User user) {
        return this.isAdmin(bot, user) || this.isOwner(bot, user);
    }

    public boolean isAdmin(Bot bot, User user) {
        return "admin".equals(this.roleOf(bot, user));
    }

    public boolean isOwner(Bot bot, User user) {
        return "owner".equals(this.roleOf(bot, user));
    }

    public boolean isMember(Bot bot, User user) {
        return "member".equals(this.roleOf(bot, user));
    }

    /**
     * 查询成员角色，统一做空值防护。
     *
     * @return 小写角色名；查询失败时返回 {@code null}
     */
    @Nullable
    private String roleOf(Bot bot, User user) {
        if (bot == null || user == null || user.getUserId() == null) {
            return null;
        }
        ActionData<GroupMemberInfoResp> info = bot.getGroupMemberInfo(this.groupId, user.getUserId(), true);
        if (info == null || info.getData() == null || info.getData().getRole() == null) {
            return null;
        }
        return info.getData().getRole().toLowerCase(Locale.ROOT);
    }

}
