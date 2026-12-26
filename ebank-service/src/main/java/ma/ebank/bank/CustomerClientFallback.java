package ma.ebank.bank;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

@Component
class CustomerClientFallback implements CustomerClient {
    @Override
    public ResponseEntity<BankViews.CustomerView> get(long id) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }
}
