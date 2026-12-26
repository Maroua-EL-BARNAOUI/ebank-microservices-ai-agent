package ma.ebank.customer;

import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("demo")
class CustomerDemoData {
    @Bean
    ApplicationRunner seedCustomers(CustomerService customers) {
        return args -> {
            customers.create(new CustomerInput("Lina", "Amrani", "lina@example.test"));
            customers.create(new CustomerInput("Yassine", "Naciri", "yassine@example.test"));
        };
    }
}
