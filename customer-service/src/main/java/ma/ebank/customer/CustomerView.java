package ma.ebank.customer;

public record CustomerView(long id, String firstName, String lastName, String email) {
    static CustomerView from(Customer customer) {
        return new CustomerView(customer.getId(), customer.getFirstName(),
                customer.getLastName(), customer.getEmail());
    }
}
