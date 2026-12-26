package ma.ebank.bank;

import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface OperationRepository extends JpaRepository<Operation, Long> {
    Page<Operation> findByAccountIdOrderByIdDesc(UUID accountId, Pageable pageable);
}
