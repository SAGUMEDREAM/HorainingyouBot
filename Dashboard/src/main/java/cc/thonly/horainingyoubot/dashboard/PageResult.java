package cc.thonly.horainingyoubot.dashboard;

import java.util.List;

/**
 * 统一分页响应。{@code page} 从 1 开始。
 */
public record PageResult<T>(List<T> items, long total, int page, int size) {

    public static int normalizePage(int page) {
        return Math.max(1, page);
    }

    public static int normalizeSize(int size) {
        if (size <= 0) {
            return 20;
        }
        return Math.min(size, 200);
    }

    public static <T> PageResult<T> of(List<T> all, int page, int size) {
        int safePage = normalizePage(page);
        int safeSize = normalizeSize(size);
        long total = all.size();
        int from = Math.min(all.size(), (safePage - 1) * safeSize);
        int to = Math.min(all.size(), from + safeSize);
        return new PageResult<>(all.subList(from, to), total, safePage, safeSize);
    }
}
