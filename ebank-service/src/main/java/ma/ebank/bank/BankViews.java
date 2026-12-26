package ma.ebank.bank;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class BankViews {
    private BankViews() {
    }

    public record AccountView(UUID id, long customerId, BigDecimal balance, String currency) {
        static AccountView from(Account account) {
            return new AccountView(account.id(), account.customerId(), account.balance(), "MAD");
        }
    }

    public record OperationView(long id, OperationType type, BigDecimal amount, BigDecimal balanceAfter,
                                Instant occurredAt, UUID otherAccountId, UUID transferId) {
    }

    public record History(List<OperationView> items, int page, int size, long totalElements) {
    }

    public record TransferView(UUID id, AccountView source, AccountView destination) {
    }

    public record CustomerView(long id, String firstName, String lastName, String email) {
    }
}
