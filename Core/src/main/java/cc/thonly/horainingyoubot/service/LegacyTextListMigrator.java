package cc.thonly.horainingyoubot.service;

import cc.thonly.horainingyoubot.data.TextListCategory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * 把旧版 data/*.txt 的一次性导入数据库。
 *
 * <p>仅在数据库对应分类为空时导入，成功后把旧文件改名为 {@code *.migrated}，
 * 避免下次启动重复导入，也保留原始内容便于回滚。</p>
 */
@Slf4j
@Component
public class LegacyTextListMigrator {

    private final TextListService textListService;

    public LegacyTextListMigrator(TextListService textListService) {
        this.textListService = textListService;
    }

    public void migrate(Path legacyFile, TextListCategory category) {
        if (legacyFile == null || !Files.isRegularFile(legacyFile)) {
            return;
        }
        try {
            List<String> lines = Files.readAllLines(legacyFile, StandardCharsets.UTF_8);
            if (lines.stream().allMatch(String::isBlank)) {
                return;
            }
            if (!this.textListService.values(category).isEmpty()) {
                return;
            }
            int added = this.textListService.addAll(category, lines);
            Path backup = legacyFile.resolveSibling(legacyFile.getFileName() + ".migrated");
            Files.move(legacyFile, backup, StandardCopyOption.REPLACE_EXISTING);
            log.info("文本配置已迁移到数据库：{} -> {}，新增 {} 条", legacyFile, category.key(), added);
        } catch (IOException e) {
            log.warn("迁移文本配置失败：{}", legacyFile, e);
        }
    }
}
