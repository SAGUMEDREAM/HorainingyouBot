package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.Group;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.GroupRepository;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * 群组数据访问。
 *
 * <p>并发约定与 {@link UserManagerImpl} 一致：读不加锁，写统一走
 * {@link DatabaseWriter}，修改类操作优先用 {@link #update}。</p>
 */
@Service
public class GroupManagerImpl {

    @Autowired
    GroupRepository groupRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    // ==================================================================
    // 读
    // ==================================================================

    public Optional<Group> getGroup(long groupId) {
        return this.groupRepository.findById(groupId);
    }

    public List<Group> findByPredicate(Predicate<Group> predicate) {
        return this.groupRepository.findAll().stream().filter(predicate).toList();
    }

    // ==================================================================
    // 原子更新
    // ==================================================================

    /** 在写临界区内重新读取群、应用修改并保存；群不存在时返回 {@code null}。 */
    @Nullable
    public Group update(long groupId, Consumer<Group> mutator) {
        return this.databaseWriter.write(() ->
                this.groupRepository.findById(groupId)
                        .map(group -> {
                            mutator.accept(group);
                            return this.groupRepository.save(group);
                        })
                        .orElse(null));
    }

    /** {@link #update} 的带返回值版本。 */
    @Nullable
    public <T> T updateAndGet(long groupId, Function<Group, T> mutator) {
        return this.databaseWriter.write(() ->
                this.groupRepository.findById(groupId)
                        .map(group -> {
                            T result = mutator.apply(group);
                            this.groupRepository.save(group);
                            return result;
                        })
                        .orElse(null));
    }

    /** 存在则更新，不存在则创建，原子执行。 */
    @Nullable
    public Group updateOrCreate(AnyMessageEvent event, Consumer<Group> mutator) {
        Long groupId = event.getGroupId();
        if (groupId == null) {
            return null;
        }
        return this.databaseWriter.write(() -> {
            Group group = this.groupRepository.findById(groupId).orElseGet(() -> this.createGroup(event));
            if (group == null) {
                return null;
            }
            mutator.accept(group);
            return this.groupRepository.save(group);
        });
    }

    // ==================================================================
    // 创建 / 保存
    // ==================================================================

    @Nullable
    public Group createGroup(AnyMessageEvent event) {
        Long groupId = event.getGroupId();
        if (groupId == null) {
            return null;
        }
        Group group = new Group(groupId,
                false,
                new ArrayList<>(),
                new CustomData()
        );
        return this.groupRepository.save(group);
    }

    @Nullable
    public Group forceCreateGroup(Group group) {
        if (group == null || group.getGroupId() == null) {
            return null;
        }
        return this.databaseWriter.write(() -> this.groupRepository.save(group));
    }

    @Nullable
    public Group forceCreateGroup(long groupId) {
        return this.forceCreateGroup(new Group(groupId, false, new ArrayList<>(), new CustomData()));
    }

    /**
     * 保存群实体。
     *
     * <p>实体若在锁外读取，等价于「最后写入者获胜」；需要累加 / 条件修改请用
     * {@link #update}。</p>
     */
    public void save(Group group) {
        if (group == null) {
            return;
        }
        this.databaseWriter.write(() -> this.groupRepository.save(group));
    }

    // ==================================================================
    // getOrCreate：快路径无锁读，慢路径加锁再确认
    // ==================================================================

    @Nullable
    public Group getOrCreate(AnyMessageEvent event) {
        Long groupId = event.getGroupId();
        if (groupId == null) {
            return null;
        }
        Optional<Group> existing = this.groupRepository.findById(groupId);
        if (existing.isPresent()) {
            return existing.get();
        }
        return this.databaseWriter.write(() ->
                this.groupRepository.findById(groupId).orElseGet(() -> this.createGroup(event)));
    }
}
