package cc.thonly.touhou_bot.command;

import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.JsonData;
import cc.thonly.horainingyoubot.repository.JsonDataRepository;
import cc.thonly.horainingyoubot.service.JsonDataService;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.touhou_bot.data.THSearchResult;
import cc.thonly.touhou_bot.sheet.ThonlyActivityClient;
import cc.thonly.touhou_bot.view.kv.THSearchView;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import com.google.gson.JsonObject;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Command
public class CommandTHSearch implements CommandEntrypoint {
    private static final long CACHE_DURATION = 12 * 60 * 60 * 1000L;
    /** 数据源从 Google Sheets 切换到 thonly.cc/excel 后，旧缓存自动失效。 */
    private static final int CACHE_SCHEMA = 2;

    @Autowired
    JsonDataService jsonDataService;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("活动搜索")
                        .withAliasName("搜索活动")
                        .withArguments("#{keyword} #{history_mode} #{reload}")
                        .withDefaultArgument("history_mode", false)
                        .withDefaultArgument("reload", false)
                        .withExecutor((bot, event, args) -> {
                            String keyword = args.getString("keyword");
                            boolean historyMode = args.getBoolean("history_mode");
                            boolean reload = args.getBoolean("reload");

                            boolean needSave = false;

                            // 读缓存：不加锁，走快照即可
                            JsonData jsonData = jsonDataService
                                    .find(JsonDataRepository.KEY_TH_SEARCHER)
                                    .orElseGet(this::emptyJsonData);

                            THSearchView view = jsonData.getView(THSearchView::new);
                            bot.sendMsg(event, "正在搜索中...", false);

                            long now = System.currentTimeMillis();

                            List<THSearchResult> results;
                            List<THSearchResult> previous = view.getResults();
                            boolean cacheValid = !reload
                                    && view.getSchema() == CACHE_SCHEMA
                                    && now - view.getTimestamp() < CACHE_DURATION;

                            // 使用缓存
                            if (cacheValid) {
                                results = previous;
                            }
                            // 刷新缓存
                            else {
                                ThonlyActivityClient.FetchResult fetched = ThonlyActivityClient.fetchAll();
                                if (!fetched.available()) {
                                    // 站点暂时不可用时优先沿用上一份缓存，避免搜索功能完全不可用
                                    if (!previous.isEmpty()) {
                                        bot.sendMsg(event, "活动数据源暂时不可用，使用上次缓存结果。", false);
                                        sendSearchResults(bot, event, previous, keyword, historyMode);
                                    } else {
                                        bot.sendMsg(event, "活动数据源暂时不可用，请稍后再试。", false);
                                    }
                                    return;
                                }
                                results = fetched.results();
                                view.setTimestamp(now);
                                view.setResult(results);
                                view.setSchema(CACHE_SCHEMA);
                                needSave = true;
                            }

                            // 落库：在写临界区内重新读取后写入，避免并发覆盖
                            if (needSave) {
                                long finalTimestamp = view.getTimestamp();
                                List<THSearchResult> finalResults = view.getResults();
                                jsonDataService.update(JsonDataRepository.KEY_TH_SEARCHER, data -> {
                                    THSearchView fresh = data.getView(THSearchView::new);
                                    fresh.setTimestamp(finalTimestamp);
                                    fresh.setResult(finalResults);
                                    fresh.setSchema(CACHE_SCHEMA);
                                });
                            }

                            sendSearchResults(bot, event, results, keyword, historyMode);
                        })
        );
    }

    private JsonData emptyJsonData() {
        JsonData data = new JsonData();
        data.setId(JsonDataRepository.KEY_TH_SEARCHER);
        data.setInternalElement(new JsonObject());
        return data;
    }

    private void sendSearchResults(Bot bot,
                                   AnyMessageEvent event,
                                   List<THSearchResult> results,
                                   String keyword,
                                   boolean historyMode) {

        long now = System.currentTimeMillis();

        List<THSearchResult> filtered = results.stream()
                .filter(r -> matches(r, keyword))
                .filter(r -> ThonlyActivityClient.isPending(r.getTime())
                        || r.getTimestamp() == null
                        || r.getTimestamp() > now
                        || historyMode)
                .sorted(Comparator.comparingLong(r -> r.getTimestamp() == null
                        ? Long.MAX_VALUE : r.getTimestamp()))
                .toList();

        if (filtered.isEmpty()) {
            bot.sendMsg(event, "❗没有找到与 " + keyword + " 相关的活动。", false);
            return;
        }

        String header = ">>>" + keyword +
                " 的搜索结果如下:\n" +
                "✨共找到 " + filtered.size() + " 个结果。\n";

        List<String> messages = new ArrayList<>();
        messages.add(header);
        for (THSearchResult r : filtered) {
            StringBuilder sb = new StringBuilder();
            appendLine(sb, "名称", r.getName());
            appendLine(sb, "状态", r.getStatus());
            appendLine(sb, "类型", r.getCategoryLabel());
            appendLine(sb, "地区", r.getArea());
            appendLine(sb, "日期", r.getTime());
            appendLine(sb, "群号", r.getGroupId());
            messages.add(sb.toString().trim());
        }
        List<Map<String, Object>> messageMerging = MsgTool.createForwardMsg(bot.getSelfId(), "蓬莱人形Bot", messages);
        bot.sendForwardMsg(event, messageMerging);
    }

    private static void appendLine(StringBuilder sb, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        sb.append(label).append(": ").append(value).append('\n');
    }

    private boolean matches(THSearchResult result, String keyword) {
        return contains(result.getName(), keyword)
                || contains(result.getGroupId(), keyword)
                || contains(result.getArea(), keyword)
                || contains(result.getTime(), keyword)
                || contains(result.getStatus(), keyword)
                || contains(result.getCategoryLabel(), keyword)
                || contains(result.getCategory(), keyword);
    }

    private boolean contains(String text, String keyword) {
        if (text == null || keyword == null) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(keyword.toLowerCase(Locale.ROOT));
    }
}
