package ma.ebank.customer;

import java.util.List;
import java.util.Map;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

@Component
class CustomerTools {
    private final CustomerService customers;

    CustomerTools(CustomerService customers) {
        this.customers = customers;
    }

    @McpTool(name = "customer_list", description = "Lister les clients.", generateOutputSchema = false)
    public List<CustomerView> list() {
        return customers.list();
    }

    @McpTool(name = "customer_get", description = "Consulter un client à partir de son identifiant numérique.")
    public CustomerView get(long id) {
        return customers.get(id);
    }

    @McpTool(name = "customer_create", description = "Créer un client avec son prénom, son nom et son e-mail.")
    public CustomerView create(String firstName, String lastName, String email) {
        return customers.create(new CustomerInput(firstName, lastName, email));
    }

    @McpTool(name = "customer_update", description = "Remplacer le prénom, le nom et l'e-mail du client indiqué.")
    public CustomerView update(long id, String firstName, String lastName, String email) {
        return customers.update(id, new CustomerInput(firstName, lastName, email));
    }

    @McpTool(name = "customer_delete", description = "Supprimer le client indiqué.")
    public Map<String, Object> delete(long id) {
        customers.delete(id);
        return Map.of("deleted", true, "id", id);
    }
}
