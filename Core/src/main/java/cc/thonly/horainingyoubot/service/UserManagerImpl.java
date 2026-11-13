package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.CustomData;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.repository.UserRepository;
import cc.thonly.horainingyoubot.util.MsgTool;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.action.common.ActionData;
import com.mikuac.shiro.dto.action.response.StrangerInfoResp;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.mikuac.shiro.dto.event.message.GroupMessageEvent;
import com.mikuac.shiro.dto.event.notice.PokeNoticeEvent;
import com.mikuac.shiro.dto.event.request.RequestEvent;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 用户数据访问。
 *
 * <h2>并发约定</h2>
 * <ul>
 *   <li><b>读</b>：不加锁，可并发；</li>
 *   <li><b>写</b>：一律经 {@link DatabaseWriter} 串行化并包裹事务；</li>
 *   <li><b>累加 / 扣减类修改</b>必须使用 {@link #update} / {@link #updateOrCreate}，
 *       不要在外部读好实体再 {@link #save}——那样是 last-write-wins，会丢更新。</li>
 * </ul>
 *
 * <p>原实现给每个方法都加了 {@code synchronized}，既无法保护「读-改-写」跨方法窗口，
 * 又因为是一把全局锁把所有用户串行化，吞吐极差。现在改为「快路径无锁读 + 慢路径单写者锁」。</p>
 */
@Service
public class UserManagerImpl {

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    // ==================================================================
    // 读
    // ==================================================================

    public Optional<User> getUser(long userId) {
        return this.userRepository.findById(userId);
    }

    public boolean hasUser(long userId) {
        return this.userRepository.existsById(userId);
    }

    public List<User> findByPredicate(Predicate<User> predicate) {
        return this.userRepository.findAll().stream().filter(predicate).toList();
    }

    // ==================================================================
    // 原子更新（推荐）
    // ==================================================================

    /**
     * 在写临界区内重新读取用户、应用修改并保存。
     *
     * <p>这是唯一能保证「累加 / 扣减」语义正确的方式：实体的读取与写回处于同一个
     * 临界区与事务内，不会与他人交错。</p>
     *
     * @param userId  用户 id
     * @param mutator 修改逻辑，入参是<b>刚从数据库读出的最新实体</b>
     * @return 保存后的实体；用户不存在时返回 {@code null}
     */
    @Nullable
    public User update(long userId, Consumer<User> mutator) {
        return this.databaseWriter.write(() ->
                this.userRepository.findById(userId)
                        .map(user -> {
                            mutator.accept(user);
                            return this.userRepository.save(user);
                        })
                        .orElse(null));
    }

    /**
     * {@link #update} 的带返回值版本，适合「先校验再修改」的场景。
     *
     * <pre>{@code
     * Boolean ok = userManager.updateAndGet(userId, user -> {
     *     EcoView eco = user.getView(EcoView::new);
     *     if (!eco.hasBalance(100)) return false;   // 余额不足，不修改
     *     eco.deductBalance(100);
     *     return true;
     * });
     * }</pre>
     */
    @Nullable
    public <T> T updateAndGet(long userId, Function<User, T> mutator) {
        return this.databaseWriter.write(() ->
                this.userRepository.findById(userId)
                        .map(user -> {
                            T result = mutator.apply(user);
                            this.userRepository.save(user);
                            return result;
                        })
                        .orElse(null));
    }

    /**
     * 存在则更新，不存在则创建，整个流程原子执行。
     *
     * @param event   消息事件，用于在用户不存在时构造新用户
     * @param mutator 修改逻辑
     */
    public User updateOrCreate(AnyMessageEvent event, Consumer<User> mutator) {
        return this.updateOrCreateAndGet(event, user -> {
            mutator.accept(user);
            return user;
        });
    }

    /**
     * {@link #updateOrCreate} 的带返回值版本，适合「先判断再修改」的场景。
     *
     * <pre>{@code
     * SignResult result = userManager.updateOrCreateAndGet(event,
     *         user -> user.getView(SignView::new).sign());
     * }</pre>
     */
    public <T> T updateOrCreateAndGet(AnyMessageEvent event, Function<User, T> mutator) {
        return this.updateOrCreateAndGet(event, mutator, null);
    }

    /**
     * {@link #updateOrCreateAndGet(AnyMessageEvent, Function)} 的扩展版本。
     *
     * <p>{@code afterMutation} 在同一个写事务内、保存实体之前执行，适合把经济扣款 /
     * 流水等副作用与用户数据修改绑定在一起，保证要么全成功要么全回滚。</p>
     */
    public <T> T updateOrCreateAndGet(AnyMessageEvent event,
                                      Function<User, T> mutator,
                                      @Nullable Consumer<User> afterMutation) {
        Long userId = event.getUserId();
        return this.databaseWriter.write(() -> {
            User user = this.userRepository.findById(userId).orElseGet(() -> this.createUser(event));
            T result = mutator.apply(user);
            if (afterMutation != null) {
                afterMutation.accept(user);
            }
            this.userRepository.save(user);
            return result;
        });
    }

    // ==================================================================
    // 创建 / 保存
    // ==================================================================

    public User createUser(AnyMessageEvent event) {
        Long userId = event.getUserId();
        GroupMessageEvent.GroupSender sender = event.getSender();
        String nickname = sender == null ? null : sender.getNickname();
        return this.userRepository.save(this.buildUser(userId, nickname));
    }

    public User forceCreateUser(User user) {
        if (user.getUserId() == null || user.getUserId() == -1L) {
            return user;
        }
        return this.databaseWriter.write(() -> this.userRepository.save(user));
    }

    public User forceCreateUser(long userId) {
        return this.forceCreateUser(this.buildUser(userId));
    }

    public User forceCreateUser(Bot bot, long userId) {
        // 网络查询放到写锁外执行（getOrCreate 路径已保证），这里保持「立即保存」语义
        return this.forceCreateUser(this.buildUser(bot, userId));
    }

    /** 构造新用户，不落库；调用方负责在写临界区内保存。 */
    private User buildUser(long userId) {
        return this.buildUser(userId, null);
    }

    private User buildUser(long userId, @Nullable String nickname) {
        String name = (nickname == null || nickname.isBlank())
                ? String.valueOf(userId)
                : nickname;
        return new User(
                userId,
                name,
                MsgTool.getUserAvatar(userId),
                false,
                false,
                1,
                new ArrayList<>(),
                new CustomData()
        );
    }

    private User buildUser(Bot bot, long userId) {
        ActionData<StrangerInfoResp> strangerInfo = bot.getStrangerInfo(userId, false);
        if (strangerInfo == null || strangerInfo.getRetCode() != 0 || strangerInfo.getData() == null) {
            return this.buildUser(userId);
        }
        return this.buildUser(userId, strangerInfo.getData().getNickname());
    }

    /**
     * 保存一个实体。
     *
     * <p><b>注意</b>：如果实体是在锁外读取的，这里等价于「最后写入者获胜」，
     * 并发修改同一用户时仍可能丢更新。累加 / 扣减类逻辑请改用 {@link #update}。</p>
     */
    public void save(User user) {
        if (user == null) {
            return;
        }
        this.databaseWriter.write(() -> this.userRepository.save(user));
    }

    // ==================================================================
    // getOrCreate：快路径无锁读，慢路径加锁再确认
    // ==================================================================

    public User getOrCreate(AnyMessageEvent event) {
        Long userId = event.getUserId();
        String nickname = event.getSender() == null ? null : event.getSender().getNickname();

        Optional<User> existing = this.userRepository.findById(userId);
        if (existing.isPresent()) {
            User user = existing.get();
            // 快路径：昵称没变，纯读返回，不进入写临界区
            if (nickname == null || nickname.isBlank() || Objects.equals(nickname, user.getUsername())) {
                return user;
            }
        }
        // 慢路径：需要创建或更新昵称，进入写临界区并重新确认状态
        return this.databaseWriter.write(() -> {
            User user = this.userRepository.findById(userId).orElse(null);
            if (user == null) {
                return this.createUser(event);
            }
            if (nickname != null && !nickname.isBlank() && !Objects.equals(nickname, user.getUsername())) {
                user.setUsername(nickname);
                return this.userRepository.save(user);
            }
            return user;
        });
    }

    public User getOrCreate(Bot bot, Long userId) {
        return this.getOrCreateInternal(userId, () -> this.buildUser(bot, userId));
    }

    public User getOrCreate(Long userId) {
        return this.getOrCreateInternal(userId, () -> this.buildUser(userId));
    }

    public User getOrCreate(RequestEvent event) {
        return this.getOrCreateInternal(event.getUserId(), () -> this.buildUser(event.getUserId()));
    }

    public User getOrCreate(PokeNoticeEvent event) {
        return this.getOrCreateInternal(event.getUserId(), () -> this.buildUser(event.getUserId()));
    }

    private User getOrCreateInternal(Long userId, Supplier<User> creator) {
        Optional<User> existing = this.userRepository.findById(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        // 修复：creator 可能包含网络请求（如 getStrangerInfo），必须在写锁外执行，
        // 否则新用户首次交互会占着全局写锁等 HTTP。
        User candidate = creator.get();
        return this.databaseWriter.write(() ->
                this.userRepository.findById(userId).orElseGet(() -> this.userRepository.save(candidate)));
    }

    /** 当前等待写锁的线程数，供监控 / 排查使用。 */
    public int queuedWriters() {
        return this.databaseWriter.queuedWriters();
    }
}
