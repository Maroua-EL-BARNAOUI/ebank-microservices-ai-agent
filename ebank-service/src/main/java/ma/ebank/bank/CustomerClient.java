package ma.ebank.bank;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@FeignClient(name = "customer-service", url = "${CUSTOMER_SERVICE_URL:}", dismiss404 = true,
        fallback = CustomerClientFallback.class)
interface CustomerClient {
    @GetMapping("/api/customers/{id}")
    ResponseEntity<BankViews.CustomerView> get(@PathVariable("id") long id);
}
