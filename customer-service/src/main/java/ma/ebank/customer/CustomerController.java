package ma.ebank.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/customers")
class CustomerController {
    private final CustomerService customers;

    CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping
    List<CustomerView> list() {
        return customers.list();
    }

    @GetMapping("/{id}")
    CustomerView get(@PathVariable @Positive long id) {
        return customers.get(id);
    }

    @PostMapping
    ResponseEntity<CustomerView> create(@RequestBody @Valid CustomerInput input) {
        CustomerView customer = customers.create(input);
        return ResponseEntity.created(URI.create("/api/customers/" + customer.id())).body(customer);
    }

    @PutMapping("/{id}")
    CustomerView update(@PathVariable @Positive long id, @RequestBody @Valid CustomerInput input) {
        return customers.update(id, input);
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable @Positive long id) {
        customers.delete(id);
        return ResponseEntity.noContent().build();
    }
}
