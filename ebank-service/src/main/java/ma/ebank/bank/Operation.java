package ma.ebank.bank;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bank_operations", indexes = @Index(columnList = "account_id,id"))
class Operation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private UUID accountId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OperationType type;

    @Column(nullable = false, precision = Money.PRECISION, scale = Money.FRACTION_DIGITS)
    private BigDecimal amount;

    @Column(nullable = false, precision = Money.PRECISION, scale = Money.FRACTION_DIGITS)
    private BigDecimal balanceAfter;

    @Column(nullable = false)
    private Instant occurredAt;

    private UUID otherAccountId;
    private UUID transferId;

    protected Operation() {
    }

    Operation(Account account, OperationType type, BigDecimal amount, Instant occurredAt,
              UUID otherAccountId, UUID transferId) {
        this.accountId = account.id();
        this.type = type;
        this.amount = amount;
        this.balanceAfter = account.balance();
        this.occurredAt = occurredAt;
        this.otherAccountId = otherAccountId;
        this.transferId = transferId;
    }

    BankViews.OperationView view() {
        return new BankViews.OperationView(id, type, amount, balanceAfter, occurredAt, otherAccountId, transferId);
    }
}
