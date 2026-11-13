package cc.thonly.horainingyoubot.repository;

import cc.thonly.horainingyoubot.data.db.MessageStat;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MessageStatRepository extends JpaRepository<MessageStat, Long> {

    Optional<MessageStat> findByGroupIdAndUserIdAndStatDate(Long groupId, Long userId, LocalDate statDate);

    @Query("""
            select m.userId, sum(m.count)
            from MessageStat m
            where m.groupId = :groupId and m.statDate between :from and :to
            group by m.userId
            order by sum(m.count) desc
            """)
    List<Object[]> topByGroup(@Param("groupId") Long groupId,
                              @Param("from") LocalDate from,
                              @Param("to") LocalDate to,
                              Pageable pageable);

    @Query("""
            select m.userId, sum(m.count)
            from MessageStat m
            where m.statDate between :from and :to
            group by m.userId
            order by sum(m.count) desc
            """)
    List<Object[]> topGlobal(@Param("from") LocalDate from,
                             @Param("to") LocalDate to,
                             Pageable pageable);
}
