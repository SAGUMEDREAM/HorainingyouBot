package cc.thonly.horainingyoubot.repository;

import cc.thonly.horainingyoubot.data.db.TextListEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TextListEntryRepository extends JpaRepository<TextListEntry, Long> {

    @Query("select e.value from TextListEntry e where e.category = :category order by e.id asc")
    List<String> findValuesByCategory(@Param("category") String category);

    List<TextListEntry> findByCategoryOrderByIdAsc(String category);

    boolean existsByCategoryAndValue(String category, String value);

    long deleteByCategory(String category);

    long deleteByCategoryAndValue(String category, String value);
}
