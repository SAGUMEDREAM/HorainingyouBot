package cc.thonly.touhou_bot.sheet;

import cc.thonly.touhou_bot.data.THSearchResult;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * thonly.cc 线下活动表格客户端。
 *
 * <p>站点的 {@code /excel} 是服务端渲染页面：数据直接写在
 * {@code table.thonly-excel tbody tr[data-id]} 里，年份通过
 * {@code ?year=YYYY} 切换，没有公开的 JSON 读取接口。
 * 因此这里用浏览器请求头抓取 HTML，再用 Jsoup 解析行数据。</p>
 *
 * <p>站点有 WAF，必须携带浏览器 User-Agent 与同源 Referer，
 * 否则请求会被拦截或返回验证页。</p>
 */
@Slf4j
public final class ThonlyActivityClient {

    public static final String SITE = "https://thonly.cc";
    public static final String PAGE = SITE + "/excel";

    /** 页面年份下拉框异常时的兜底范围。 */
    private static final int[] FALLBACK_YEARS = {2024, 2025, 2026, 2027, 2028, 2029, 2030, 2031};

    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36";
    private static final Pattern DATE_PATTERN =
            Pattern.compile("^(\\d{4})[/.\\-](\\d{1,2})[/.\\-](\\d{1,2})$");
    private static final ZoneId SITE_ZONE = ZoneId.of("Asia/Shanghai");
    private static final long REQUEST_INTERVAL_MILLIS = 900L;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private ThonlyActivityClient() {
    }

    /** 抓取全部年份；有任意一页成功即视为可用。 */
    public static FetchResult fetchAll() {
        long now = System.currentTimeMillis();
        List<THSearchResult> results = new ArrayList<>();
        Set<Integer> fetchedYears = new LinkedHashSet<>();
        int succeeded = 0;
        int failed = 0;

        Page first;
        try {
            first = parsePage(fetch(PAGE), currentYearFallback(), now);
        } catch (Exception e) {
            log.error("thonly.cc 活动页面请求失败", e);
            return new FetchResult(List.of(), 0, 1);
        }
        if (first.results().isEmpty()) {
            log.warn("thonly.cc 活动页面未解析到任何数据，可能被 WAF 拦截");
            return new FetchResult(List.of(), 0, 1);
        }
        results.addAll(first.results());
        succeeded++;
        if (first.year() > 0) {
            fetchedYears.add(first.year());
        }

        List<Integer> years = first.years().isEmpty()
                ? fallbackYears()
                : first.years();
        for (int year : years) {
            if (fetchedYears.contains(year)) {
                continue;
            }
            try {
                Thread.sleep(REQUEST_INTERVAL_MILLIS);
                Page page = parsePage(fetch(PAGE + "?year=" + year), year, now);
                results.addAll(page.results());
                fetchedYears.add(year);
                succeeded++;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                failed++;
                log.warn("thonly.cc 活动页面抓取失败：year={}", year, e);
            }
        }
        return new FetchResult(dedupe(results), succeeded, failed);
    }

    /**
     * 解析单页 HTML。
     *
     * @param html        页面内容
     * @param requestedYear 请求的年份；页面自带 {@code data-year} 时优先使用页面值
     * @param now         当前时间，用于判定非法日期
     */
    static Page parsePage(String html, int requestedYear, long now) {
        Document document = Jsoup.parse(html, SITE);
        Element table = document.selectFirst("table.thonly-excel");
        if (table == null) {
            throw new IllegalStateException("页面缺少活动表格，可能被 WAF 拦截");
        }
        int pageYear = parseInt(table.attr("data-year"), requestedYear);

        List<Integer> years = new ArrayList<>();
        for (Element option : document.select("select#thonly-year option")) {
            int year = parseInt(option.attr("value"), 0);
            if (year > 0) {
                years.add(year);
            }
        }

        List<THSearchResult> results = new ArrayList<>();
        Elements rows = document.select("table.thonly-excel tbody tr[data-id]");
        for (Element row : rows) {
            Elements cells = row.children();
            if (cells.size() < 5) {
                continue;
            }
            String name = cells.get(1).text().trim();
            if (name.isEmpty()) {
                continue;
            }
            String category = row.attr("data-category").trim().toLowerCase(Locale.ROOT);
            String time = cells.get(3).text().trim();
            results.add(new THSearchResult(
                    row.attr("data-id").trim(),
                    cells.get(0).text().trim(),
                    name,
                    cells.get(2).text().trim(),
                    time,
                    cells.get(4).text().trim(),
                    category,
                    categoryLabel(category),
                    pageYear,
                    parseTimestamp(time, now)
            ));
        }
        return new Page(pageYear, years, results);
    }

    /** 日期是否为「暂无 / 待定 / 假期」等无法排序的文本。 */
    public static boolean isPending(String time) {
        if (time == null || time.isBlank() || "暂无".equals(time.trim())) {
            return true;
        }
        Matcher matcher = DATE_PATTERN.matcher(time.trim());
        if (!matcher.matches()) {
            return true;
        }
        try {
            LocalDate.of(Integer.parseInt(matcher.group(1)),
                    Integer.parseInt(matcher.group(2)),
                    Integer.parseInt(matcher.group(3)));
            return false;
        } catch (DateTimeException | NumberFormatException e) {
            return true;
        }
    }

    public static String categoryLabel(String category) {
        if (category == null || category.isBlank()) {
            return "其他";
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "tho" -> "THO";
            case "thp" -> "THP&茶会";
            case "school" -> "高校例会";
            case "live" -> "Live&音乐会";
            default -> category;
        };
    }

    private static long parseTimestamp(String time, long now) {
        if (isPending(time)) {
            return Long.MAX_VALUE;
        }
        Matcher matcher = DATE_PATTERN.matcher(time.trim());
        matcher.matches();
        LocalDate date = LocalDate.of(Integer.parseInt(matcher.group(1)),
                Integer.parseInt(matcher.group(2)),
                Integer.parseInt(matcher.group(3)));
        return date.atStartOfDay(SITE_ZONE).toInstant().toEpochMilli();
    }

    private static String fetch(String url) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,"
                        + "image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
                .header("Referer", PAGE)
                .header("Upgrade-Insecure-Requests", "1")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "same-origin")
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IOException("HTTP " + response.statusCode() + " for " + url);
        }
        return response.body();
    }

    private static List<THSearchResult> dedupe(List<THSearchResult> results) {
        Map<String, THSearchResult> unique = new LinkedHashMap<>();
        for (THSearchResult result : results) {
            String key = result.getYear() + ":" + (result.getId() == null || result.getId().isBlank()
                    ? result.getName() + "|" + result.getTime() + "|" + result.getGroupId()
                    : result.getId());
            unique.putIfAbsent(key, result);
        }
        return new ArrayList<>(unique.values());
    }

    private static List<Integer> fallbackYears() {
        List<Integer> years = new ArrayList<>(FALLBACK_YEARS.length);
        for (int year : FALLBACK_YEARS) {
            years.add(year);
        }
        return years;
    }

    private static int currentYearFallback() {
        return LocalDate.now(SITE_ZONE).getYear();
    }

    private static int parseInt(String value, int fallback) {
        try {
            return Integer.parseInt(value == null ? "" : value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public record Page(int year, List<Integer> years, List<THSearchResult> results) {
    }

    public record FetchResult(List<THSearchResult> results, int pagesSucceeded, int pagesFailed) {
        public boolean available() {
            return this.pagesSucceeded > 0;
        }
    }
}
