package ma.ebank.chat;

import java.util.List;

enum BankTool {
    CUSTOMER_LIST("customer-service", "customer_list"),
    CUSTOMER_GET("customer-service", "customer_get"),
    CUSTOMER_CREATE("customer-service", "customer_create", "Créer un client", "firstName", "lastName", "email"),
    CUSTOMER_UPDATE("customer-service", "customer_update", "Modifier un client", "id", "firstName", "lastName", "email"),
    CUSTOMER_DELETE("customer-service", "customer_delete", "Supprimer un client", "id"),
    BANK_GET("ebank-service", "bank_get"),
    BANK_LIST("ebank-service", "bank_list"),
    BANK_CUSTOMER("ebank-service", "bank_customer"),
    BANK_HISTORY("ebank-service", "bank_history"),
    BANK_CREATE("ebank-service", "bank_create", "Créer un compte", "customerId"),
    BANK_CREDIT("ebank-service", "bank_credit", "Créditer un compte (MAD)", "id", "amount"),
    BANK_DEBIT("ebank-service", "bank_debit", "Débiter un compte (MAD)", "id", "amount"),
    BANK_TRANSFER("ebank-service", "bank_transfer", "Effectuer un virement (MAD)", "sourceId", "destinationId", "amount");

    final String server;
    final String toolName;
    final String actionLabel;
    final List<String> fields;

    BankTool(String server, String toolName) {
        this(server, toolName, null);
    }

    BankTool(String server, String toolName, String actionLabel, String... fields) {
        this.server = server;
        this.toolName = toolName;
        this.actionLabel = actionLabel;
        this.fields = List.of(fields);
    }

    boolean mutatesData() {
        return actionLabel != null;
    }
}
