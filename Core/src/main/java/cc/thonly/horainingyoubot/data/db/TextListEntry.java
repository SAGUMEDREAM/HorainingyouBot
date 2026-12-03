package cc.thonly.horainingyoubot.data.db;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * 通用文本列表条目，承接原先散落在 data/*.txt 的配置。
 */
@Entity
@Table(name = "text_list_entry",
        indexes = @Index(name = "idx_text_list_category", columnList = "category"),
        uniqueConstraints = @UniqueConstraint(name = "uk_text_list_category_value",
                columnNames = {"category", "entry_value"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class TextListEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String category;

    @Column(name = "entry_value")
    private String value;

    private LocalDateTime createdAt;
}
