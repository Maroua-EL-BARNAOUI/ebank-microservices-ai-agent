package ma.ebank.bank;

import static ma.ebank.bank.BankViews.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class BankTools {
    private final BankService bank;

    BankTools(BankService bank) {
        this.bank = bank;
    }

    @McpTool(name = "bank_create", description = "Créer un compte MAD à solde nul pour le client indiqué.")
    public AccountView create(long customerId) {
        return bank.create(customerId);
    }

    @McpTool(name = "bank_get", description = "Lire le compte MAD et son solde à partir de son UUID.")
    public AccountView get(UUID id) {
        return bank.get(id);
    }

    @McpTool(name = "bank_list", description = "Lister les comptes d'un client.", generateOutputSchema = false)
    public List<AccountView> list(long customerId) {
        return bank.list(customerId);
    }

    @McpTool(name = "bank_customer", description = "Consulter le client associé à l'UUID d'un compte.")
    public CustomerView customer(UUID id) {
        return bank.customer(id);
    }

    @McpTool(name = "bank_history", description = "Consulter l'historique du compte par UUID. Page à partir de 0, taille de 1 à 100.")
    public History history(UUID id, int page, int size) {
        return bank.history(id, page, size);
    }

    @McpTool(name = "bank_credit", description = "Créditer un compte en MAD. Fournir le montant en chaîne décimale, ex. 25.50.")
    public AccountView credit(UUID id, String amount) {
        return bank.credit(id, decimalAmount(amount));
    }

    @McpTool(name = "bank_debit", description = "Débiter un compte en MAD. Fournir le montant en chaîne décimale, ex. 25.50.")
    public AccountView debit(UUID id, String amount) {
        return bank.debit(id, decimalAmount(amount));
    }

    @McpTool(name = "bank_transfer", description = "Virer des MAD entre deux UUID. Montant en chaîne décimale, ex. 25.50.")
    public TransferView transfer(UUID sourceId, UUID destinationId, String amount) {
        return bank.transfer(sourceId, destinationId, decimalAmount(amount));
    }

    private BigDecimal decimalAmount(String amount) {
        if (amount == null || !amount.matches("[0-9]{1,15}(?:\\.[0-9]{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Montant décimal MAD invalide.");
        }
        return new BigDecimal(amount);
    }
}
