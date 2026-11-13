package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.data.task.DailyTask;
import cc.thonly.horainingyoubot.data.task.DailyTaskView;
import cc.thonly.horainingyoubot.repository.UserRepository;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 每日任务进度与奖励领取。
 */
@Service
public class DailyTaskService {

    @Autowired
    UserRepository userRepository;

    @Autowired
    DatabaseWriter databaseWriter;

    @Autowired
    EconomyService economyService;

    /** 在已持有写锁 / 事务内调用。 */
    public void incrementLocked(User user, DailyTask task) {
        if (user == null || task == null) {
            return;
        }
        new DailyTaskView(user, user.getCustomData()).increment(task);
    }

    public DailyTaskView view(User user) {
        return new DailyTaskView(user, user.getCustomData());
    }

    /** 领取单个任务奖励；扣减、加钱、标记领取在同一个事务内完成。 */
    public ClaimResult claim(AnyMessageEvent event, DailyTask task) {
        return this.databaseWriter.write(() -> {
            User user = this.userRepository.findById(event.getUserId()).orElse(null);
            if (user == null) {
                return ClaimResult.USER_NOT_FOUND;
            }
            DailyTaskView view = new DailyTaskView(user, user.getCustomData());
            if (!view.isComplete(task)) {
                return ClaimResult.NOT_COMPLETE;
            }
            if (!view.markClaimed(task)) {
                return ClaimResult.ALREADY_CLAIMED;
            }
            this.economyService.applyDeltaLocked(
                    user,
                    task.reward(),
                    EconomyTransaction.TYPE_TASK,
                    "每日任务：" + task.displayName());
            this.userRepository.save(user);
            return ClaimResult.SUCCESS;
        });
    }

    public enum ClaimResult {
        SUCCESS,
        NOT_COMPLETE,
        ALREADY_CLAIMED,
        USER_NOT_FOUND
    }
}
