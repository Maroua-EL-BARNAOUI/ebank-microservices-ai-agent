package ma.ebank.bank;

import static ma.ebank.bank.BankViews.*;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ResponseStatusException;

@Service
@Validated
public class BankService {
    private final AccountRepository accounts;
    private final OperationRepository operations;
    private final CustomerDirectory customers;

    BankService(AccountRepository accounts, OperationRepository operations, CustomerDirectory customers) {
        this.accounts = accounts;
        this.operations = operations;
        this.customers = customers;
    }

    public AccountView create(@Positive long customerId) {
        customers.get(customerId);
        return AccountView.from(accounts.save(new Account(customerId)));
    }

    @Transactional(readOnly = true)
    public AccountView get(@NotNull UUID id) {
        return AccountView.from(find(id));
    }

    @Transactional(readOnly = true)
    public List<AccountView> list(@Positive long customerId) {
        return accounts.findByCustomerIdOrderById(customerId).stream().map(AccountView::from).toList();
    }

    public CustomerView customer(@NotNull UUID id) {
        return customers.get(find(id).customerId());
    }

    @Transactional
    public AccountView credit(@NotNull UUID id, BigDecimal amount) {
        BigDecimal value = Money.amount(amount);
        Account account = lock(id);
        account.credit(value);
        operations.save(new Operation(account, OperationType.CREDIT, value, Instant.now(), null, null));
        return AccountView.from(account);
    }

    @Transactional
    public AccountView debit(@NotNull UUID id, BigDecimal amount) {
        BigDecimal value = Money.amount(amount);
        Account account = lock(id);
        account.debit(value);
        operations.save(new Operation(account, OperationType.DEBIT, value, Instant.now(), null, null));
        return AccountView.from(account);
    }

    @Transactional
    public TransferView transfer(@NotNull UUID sourceId, @NotNull UUID destinationId, BigDecimal amount) {
        BigDecimal value = Money.amount(amount);
        int order = sourceId.compareTo(destinationId);
        if (order == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Les deux comptes doivent être distincts.");
        }
        // La même séquence de verrouillage s'applique aux virements dans les deux sens.
        Account first = lock(order < 0 ? sourceId : destinationId);
        Account second = lock(order < 0 ? destinationId : sourceId);
        Account source = order < 0 ? first : second;
        Account destination = order < 0 ? second : first;
        source.debit(value);
        destination.credit(value);
        UUID transferId = UUID.randomUUID();
        Instant now = Instant.now();
        operations.save(new Operation(source, OperationType.TRANSFER_OUT, value, now, destinationId, transferId));
        operations.save(new Operation(destination, OperationType.TRANSFER_IN, value, now, sourceId, transferId));
        return new TransferView(transferId, AccountView.from(source), AccountView.from(destination));
    }

    @Transactional(readOnly = true)
    public History history(@NotNull UUID id, @Min(0) @Max(1_000_000) int page, @Min(1) @Max(100) int size) {
        find(id);
        var result = operations.findByAccountIdOrderByIdDesc(id, PageRequest.of(page, size));
        return new History(result.map(Operation::view).getContent(), page, size, result.getTotalElements());
    }

    private Account find(UUID id) {
        return accounts.findById(id).orElseThrow(BankService::accountNotFound);
    }

    private Account lock(UUID id) {
        return accounts.findForUpdate(id).orElseThrow(BankService::accountNotFound);
    }

    private static ResponseStatusException accountNotFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Compte introuvable.");
    }
}
