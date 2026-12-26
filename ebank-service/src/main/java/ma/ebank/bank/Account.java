package ma.ebank.bank;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "accounts")
class Account {
    @Id
    private UUID id;

    @Column(nullable = false)
    private long customerId;

    @Column(nullable = false, precision = Money.PRECISION, scale = Money.FRACTION_DIGITS)
    private BigDecimal balance;

    protected Account() {
    }

    Account(long customerId) {
        this.id = UUID.randomUUID();
        this.customerId = customerId;
        this.balance = Money.ZERO;
    }

    UUID id() {
        return id;
    }

    long customerId() {
        return customerId;
    }

    BigDecimal balance() {
        return balance;
    }

    void credit(BigDecimal amount) {
        balance = Money.credit(balance, amount);
    }

    void debit(BigDecimal amount) {
        balance = Money.debit(balance, amount);
    }
}
