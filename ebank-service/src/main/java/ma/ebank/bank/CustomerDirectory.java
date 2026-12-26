package ma.ebank.bank;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class CustomerDirectory {
    private final CustomerClient client;

    CustomerDirectory(CustomerClient client) {
        this.client = client;
    }

    BankViews.CustomerView get(long id) {
        var response = client.get(id);
        if (response.getStatusCode() == HttpStatus.NOT_FOUND) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Client introuvable.");
        }
        var customer = response.getBody();
        if (!response.getStatusCode().is2xxSuccessful() || customer == null || customer.id() != id) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Le service client est temporairement indisponible.");
        }
        return customer;
    }
}
