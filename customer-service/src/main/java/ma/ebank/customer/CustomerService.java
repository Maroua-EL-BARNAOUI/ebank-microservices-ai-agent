package ma.ebank.customer;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ResponseStatusException;

@Service
@Validated
public class CustomerService {
    private final CustomerRepository repository;

    CustomerService(CustomerRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public List<CustomerView> list() {
        return repository.findAll(Sort.by("id")).stream().map(CustomerView::from).toList();
    }

    @Transactional(readOnly = true)
    public CustomerView get(@Positive long id) {
        return CustomerView.from(find(id));
    }

    @Transactional
    public CustomerView create(@Valid CustomerInput input) {
        return save(new Customer(input));
    }

    @Transactional
    public CustomerView update(@Positive long id, @Valid CustomerInput input) {
        Customer customer = find(id);
        customer.update(input);
        return save(customer);
    }

    @Transactional
    public void delete(@Positive long id) {
        repository.delete(find(id));
    }

    private Customer find(long id) {
        return repository.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Client introuvable."));
    }

    private CustomerView save(Customer customer) {
        try {
            return CustomerView.from(repository.saveAndFlush(customer));
        } catch (DataIntegrityViolationException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Adresse e-mail déjà utilisée.", exception);
        }
    }
}
