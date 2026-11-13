package cc.thonly.horainingyoubot.repository;

import cc.thonly.horainingyoubot.data.db.EconomyTransaction;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EconomyTransactionRepository extends JpaRepository<EconomyTransaction, Long> {

    List<EconomyTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Limit limit);

    Page<EconomyTransaction> findAllByOrderByCreatedAtDescIdDesc(Pageable pageable);

    Page<EconomyTransaction> findByUserIdOrderByCreatedAtDescIdDesc(Long userId, Pageable pageable);

    Page<EconomyTransaction> findByTypeOrderByCreatedAtDescIdDesc(String type, Pageable pageable);

    Page<EconomyTransaction> findByUserIdAndTypeOrderByCreatedAtDescIdDesc(Long userId, String type,
                                                                          Pageable pageable);
}
