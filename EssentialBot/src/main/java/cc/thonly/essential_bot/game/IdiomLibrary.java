package cc.thonly.essential_bot.game;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 成语词库，随插件 jar 打包在 {@code idioms.txt}。
 */
@Component
public class IdiomLibrary {

    private static final Logger LOG = LoggerFactory.getLogger(IdiomLibrary.class);
    private static final String RESOURCE = "/idioms.txt";

    private final List<String> idioms = new ArrayList<>();
    private final Set<String> index = new HashSet<>();

    @PostConstruct
    public void load() {
        try (InputStream in = IdiomLibrary.class.getResourceAsStream(RESOURCE)) {
            if (in == null) {
                LOG.warn("未找到成语词库 {}，成语接龙将不可用", RESOURCE);
                return;
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = reader.readLine()) != null) {
                String idiom = line.trim();
                if (idiom.length() >= 2 && this.index.add(idiom)) {
                    this.idioms.add(idiom);
                }
            }
            LOG.info("成语词库加载完成：{} 条", this.idioms.size());
        } catch (Exception e) {
            LOG.error("成语词库加载失败", e);
        }
    }

    public boolean available() {
        return !this.idioms.isEmpty();
    }

    public boolean contains(String text) {
        return text != null && this.index.contains(text.trim());
    }

    public String random() {
        if (this.idioms.isEmpty()) {
            return "一心一意";
        }
        return this.idioms.get(ThreadLocalRandom.current().nextInt(this.idioms.size()));
    }

    public static String firstChar(String idiom) {
        return idiom == null || idiom.isEmpty() ? "" : idiom.substring(0, 1);
    }

    public static String lastChar(String idiom) {
        return idiom == null || idiom.isEmpty() ? "" : idiom.substring(idiom.length() - 1);
    }
}
