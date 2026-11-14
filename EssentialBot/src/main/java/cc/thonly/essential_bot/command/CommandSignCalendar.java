package cc.thonly.essential_bot.command;

import cc.thonly.essential_bot.view.custom.SignView;
import cc.thonly.horainingyoubot.browser.MarkdownImageFactory;
import cc.thonly.horainingyoubot.browser.MarkdownScene;
import cc.thonly.horainingyoubot.command.Command;
import cc.thonly.horainingyoubot.command.CommandEntrypoint;
import cc.thonly.horainingyoubot.command.CommandNode;
import cc.thonly.horainingyoubot.command.Commands;
import cc.thonly.horainingyoubot.data.db.User;
import cc.thonly.horainingyoubot.service.UserManagerImpl;
import cc.thonly.horainingyoubot.util.MsgTool;
import cc.thonly.horainingyoubot.util.TimeUtils;
import com.mikuac.shiro.common.utils.ArrayMsgUtils;
import com.mikuac.shiro.core.Bot;
import com.mikuac.shiro.dto.event.message.AnyMessageEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 签到月历。
 *
 * <pre>
 * /签到月历
 * /签到月历 2026-10
 * /签到月历 图片
 * </pre>
 */
@Slf4j
@Command
public class CommandSignCalendar implements CommandEntrypoint {

    @Autowired
    UserManagerImpl userManager;

    @Autowired
    MarkdownImageFactory markdownImageFactory;

    @Override
    public void registerCommand(Commands commands) {
        commands.registerCommand(
                CommandNode.createRoot("签到月历")
                        .withAliasName("月历", "sign-calendar")
                        .withArguments("#{month} #{mode}")
                        .withDescription("查看本月签到月历与连续签到天数")
                        .withCooldown(3)
                        .withExecutor((bot, event, args) -> {
                            User user = this.userManager.getOrCreate(event);
                            SignView view = new SignView(user, user.getCustomData());

                            String monthValue = args.getString("month");
                            String modeValue = args.getString("mode");
                            // 支持 /签到月历 图片（此时第一个参数其实是模式）
                            if (isImage(monthValue) && modeValue == null) {
                                modeValue = monthValue;
                                monthValue = null;
                            }

                            YearMonth month = resolveMonth(monthValue);
                            if (isImage(modeValue)) {
                                this.replyImage(bot, event, view, month);
                            } else {
                                MsgTool.reply(bot, event, this.renderText(view, month));
                            }
                        })
        );
    }

    private String renderText(SignView view, YearMonth month) {
        Set<LocalDate> signed = view.signedDateSet();
        LocalDate today = TimeUtils.today();
        StringBuilder sb = new StringBuilder();
        sb.append(month.getYear()).append("年").append(month.getMonthValue()).append("月 签到月历\n");
        sb.append("一  二  三  四  五  六  日\n");

        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int i = 0; i < offset; i++) {
            sb.append("    ");
        }
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            LocalDate date = month.atDay(day);
            sb.append(String.format("%2d%s ", day, mark(signed, date, today)));
            if ((offset + day) % 7 == 0) {
                sb.append('\n');
            }
        }
        if ((offset + month.lengthOfMonth()) % 7 != 0) {
            sb.append('\n');
        }
        sb.append("\n√ 已签到   ○ 今天   × 未签到   · 未到\n");
        sb.append("本月签到：").append(view.monthSignedCount(month)).append(" 天");
        sb.append("   连续签到：").append(view.streak()).append(" 天");
        return sb.toString();
    }

    private void replyImage(Bot bot, AnyMessageEvent event, SignView view, YearMonth month) {
        try {
            byte[] image = this.markdownImageFactory.render(
                    MarkdownScene.SIGN.apply(this.renderMarkdown(view, month))).get();
            MsgTool.reply(bot, event, ArrayMsgUtils.builder().img(image).build());
        } catch (Exception e) {
            log.warn("签到月历图片生成失败，回退文本", e);
            MsgTool.reply(bot, event, this.renderText(view, month));
        }
    }

    private String renderMarkdown(SignView view, YearMonth month) {
        Set<LocalDate> signed = view.signedDateSet();
        LocalDate today = TimeUtils.today();

        List<String> cells = new ArrayList<>();
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        for (int i = 0; i < offset; i++) {
            cells.add("");
        }
        for (int day = 1; day <= month.lengthOfMonth(); day++) {
            LocalDate date = month.atDay(day);
            cells.add(day + mark(signed, date, today));
        }
        while (cells.size() % 7 != 0) {
            cells.add("");
        }

        StringBuilder md = new StringBuilder("## ")
                .append(month.getYear()).append("年").append(month.getMonthValue())
                .append("月 签到月历\n\n");
        md.append("| 一 | 二 | 三 | 四 | 五 | 六 | 日 |\n");
        md.append("|---|---|---|---|---|---|---|\n");
        for (int i = 0; i < cells.size(); i += 7) {
            md.append("| ").append(String.join(" | ", cells.subList(i, i + 7))).append(" |\n");
        }
        md.append("\n√ 已签到　○ 今天　× 未签到　· 未到\n\n");
        md.append("本月签到：").append(view.monthSignedCount(month)).append(" 天");
        md.append("　连续签到：").append(view.streak()).append(" 天");
        return md.toString();
    }

    private static String mark(Set<LocalDate> signed, LocalDate date, LocalDate today) {
        if (signed.contains(date)) {
            return "√";
        }
        if (date.isAfter(today)) {
            return "·";
        }
        if (date.equals(today)) {
            return "○";
        }
        return "×";
    }

    private static YearMonth resolveMonth(String value) {
        if (value == null || value.isBlank()) {
            return YearMonth.from(TimeUtils.today());
        }
        try {
            String[] parts = value.trim().split("-");
            if (parts.length == 2) {
                return YearMonth.of(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
            }
        } catch (Exception ignored) {
            // 非法月份回退到当前月
        }
        return YearMonth.from(TimeUtils.today());
    }

    private static boolean isImage(String mode) {
        if (mode == null) {
            return false;
        }
        String value = mode.trim().toLowerCase(Locale.ROOT);
        return value.equals("图片") || value.equals("image") || value.equals("png");
    }
}
