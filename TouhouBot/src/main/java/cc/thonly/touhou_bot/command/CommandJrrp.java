package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.touhou_bot.TouhouBot;
import cc.thonly.touhou_bot.view.custom.JRRPView;
import cc.thonly.touhou_bot.data.TouhouFortuneSlips;
import cc.thonly.horainingyoubot.service.EconomyService;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.TimeUtils;
import com.google.gson.Gson;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.model.ArrayMsg;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

@Command
public class CommandJrrp implements CommandEntrypoint {
    private static final int DUPLICATE_REWARD = 30;
    private static final int COLLECTION_SIZE = 10;

    private TouhouFortuneSlips cachedContent = null;
    private final Map<String, List<String>> fortuneMap = new HashMap<>();
    private final Random random = new Random();
    @Autowired
    UserManagerImpl userManager;

    @Autowired
    EconomyService economyService;

    @Override
    public void registerCommand(Commands commands) {
        this.loadFortunes();

        commands.registerCommand(
                CommandNode.createRoot("jrrp")
                        .withAliasName("今日人品")
                        .withExecutor((bot, event, args) -> {

                            // 并发修复：判定「今天是否已抽」与写入结果放在同一临界区，
                            // 否则并发请求会各抽一次、互相覆盖。
                            AtomicBoolean duplicate = new AtomicBoolean(false);
                            AtomicReference<String> typeRef = new AtomicReference<>();

                            JrrpResult result = this.userManager.updateOrCreateAndGet(
                                    event,
                                    user -> {
                                        JRRPView view = user.getView(JRRPView::new);
                                        if (!view.isToday()) {
                                            int value = ThreadLocalRandom.current().nextInt(140) + 1;
                                            String type = this.typeForLuck(value);
                                            boolean alreadyCollected = view.isCollected(type);
                                            view.setTodayResult(type, this.randomOf(type), value);
                                            duplicate.set(alreadyCollected);
                                            typeRef.set(type);
                                        }
                                        return new JrrpResult(
                                                view.getValue(),
                                                view.getFortune(),
                                                view.getType(),
                                                view.collectionCount());
                                    },
                                    user -> {
                                        if (duplicate.get()) {
                                            this.economyService.applyDeltaLocked(
                                                    user,
                                                    DUPLICATE_REWARD,
                                                    EconomyTransaction.TYPE_JRRP,
                                                    "重复御神签：" + typeRef.get());
                                        }
                                    });

                            if (result == null) {
                                return;
                            }

                            StringBuilder text = new StringBuilder();
                            text.append(getTimeMessage())
                                    .append("\n你今天的运气值是: ").append((int) (result.value() / 1.4))
                                    .append("\n御神签类型：").append(result.type() == null ? "未知" : result.type())
                                    .append("\n抽到的御神签是：\n").append(result.fortune());
                            if (duplicate.get()) {
                                text.append("\n重复签文，已折算 ").append(DUPLICATE_REWARD).append(" 円");
                            }
                            text.append("\n图鉴收集：").append(result.collectionCount())
                                    .append("/").append(COLLECTION_SIZE);

                            List<ArrayMsg> msg = ArrayMsgUtils.builder()
                                    .reply(event.getMessageId())
                                    .at(event.getUserId())
                                    .text("\n" + text)
                                    .build();

                            bot.sendMsg(event, msg, false);
                        })
        );
    }

    /** jrrp 结果快照，避免把实体带出写临界区。 */
    private record JrrpResult(int value, String fortune, String type, int collectionCount) {
    }

    private String typeForLuck(int luck) {
        if (luck <= 14) return "大凶";
        if (luck <= 28) return "凶";
        if (luck <= 42) return "小凶";
        if (luck <= 56) return "空";
        if (luck <= 70) return "末吉";
        if (luck <= 84) return "吉";
        if (luck <= 98) return "小吉";
        if (luck <= 112) return "中吉";
        if (luck <= 126) return "大吉";
        return "纯粹";
    }

    private String randomOf(String type) {
        List<String> list = fortuneMap.get(type);
        if (list == null || list.isEmpty()) return "（签文缺失）";
        return list.get(random.nextInt(list.size()));
    }

    private String getTimeMessage() {
        int hour = TimeUtils.now().getHour();
        if (hour >= 6 && hour < 12) return "早上好！";
        if (hour < 14) return "中午好！";
        if (hour < 18) return "下午好！";
        return "晚上好！";
    }

    private void loadFortunes() {
        TouhouFortuneSlips data = getListFromJsonFile();
        if (data == null) return;

        for (TouhouFortuneSlips.Item slip : data.getSlips()) {
            List<String> content = slip.getContent();
            String text = String.join("\n", content);

            String first = content.get(0);

            addIfMatch("大凶", first, text);
            addIfMatch("凶", first, text);
            addIfMatch("小凶", first, text);
            addIfMatch("空", first, text);
            addIfMatch("末吉", first, text);
            addIfMatch("吉", first, text);
            addIfMatch("小吉", first, text);
            addIfMatch("中吉", first, text);
            addIfMatch("大吉", first, text);
            addIfMatch("纯粹", first, text);
        }
    }

    private void addIfMatch(String key, String text, String full) {
        if (!text.contains(key)) return;
        this.fortuneMap.computeIfAbsent(key, k -> new ArrayList<>()).add(full);
    }

    public TouhouFortuneSlips getListFromJsonFile() {
        if (this.cachedContent != null) return this.cachedContent;

        try (InputStream is = TouhouBot.class.getResourceAsStream(
                "/static/assets/Touhou_Fortune_Slips.json")) {

            if (is == null) throw new RuntimeException("签文文件不存在");

            String json = new String(is.readAllBytes(), StandardCharsets.UTF_8);
            this.cachedContent = new Gson().fromJson(json, TouhouFortuneSlips.class);
            return this.cachedContent;

        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
