package cc.thonly.horainingyoubot.util;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/**
 * 统一时区入口。
 *
 * <p>服务器默认时区可能是 UTC，签到、抽老婆、每日次数等「今天」判断
 * 必须按业务时区计算，否则会在错误的时刻跨天。</p>
 */
public final class TimeUtils {

    private static volatile ZoneId zone = ZoneId.of("Asia/Shanghai");

    private TimeUtils() {
    }

    public static void setZoneId(String zoneId) {
        if (zoneId == null || zoneId.isBlank()) {
            return;
        }
        try {
            zone = ZoneId.of(zoneId.trim());
        } catch (Exception ignored) {
            // 非法配置保持默认值
        }
    }

    public static ZoneId zone() {
        return zone;
    }

    public static LocalDate today() {
        return LocalDate.now(zone);
    }

    public static LocalTime now() {
        return LocalTime.now(zone);
    }
}
