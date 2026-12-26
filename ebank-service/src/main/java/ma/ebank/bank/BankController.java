package ma.ebank.bank;

import static ma.ebank.bank.BankViews.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BankController {
    private final BankService bank;

    BankController(BankService bank) {
        this.bank = bank;
    }

    @PostMapping("/api/accounts")
    ResponseEntity<AccountView> create(@RequestBody @Valid BankInputs.CreateAccount input) {
        AccountView account = bank.create(input.customerId());
        return ResponseEntity.created(URI.create("/api/accounts/" + account.id())).body(account);
    }

    @GetMapping("/api/accounts")
    List<AccountView> list(@RequestParam @Positive long customerId) {
        return bank.list(customerId);
    }

    @GetMapping("/api/accounts/{id}")
    AccountView get(@PathVariable UUID id) {
        return bank.get(id);
    }

    @GetMapping("/api/accounts/{id}/customer")
    CustomerView customer(@PathVariable UUID id) {
        return bank.customer(id);
    }

    @PostMapping("/api/accounts/{id}/credit")
    AccountView credit(@PathVariable UUID id, @RequestBody @Valid BankInputs.Amount input) {
        return bank.credit(id, input.amount());
    }

    @PostMapping("/api/accounts/{id}/debit")
    AccountView debit(@PathVariable UUID id, @RequestBody @Valid BankInputs.Amount input) {
        return bank.debit(id, input.amount());
    }

    @PostMapping("/api/transfers")
    TransferView transfer(@RequestBody @Valid BankInputs.Transfer input) {
        return bank.transfer(input.sourceId(), input.destinationId(), input.amount());
    }

    @GetMapping("/api/accounts/{id}/operations")
    History history(@PathVariable UUID id,
                    @RequestParam(defaultValue = "0") @Min(0) @Max(1_000_000) int page,
                    @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return bank.history(id, page, size);
    }
}
