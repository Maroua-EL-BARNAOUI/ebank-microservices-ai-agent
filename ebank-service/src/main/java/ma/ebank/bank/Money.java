package ma.ebank.bank;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

final class Money {
    static final int INTEGER_DIGITS = 15;
    static final int FRACTION_DIGITS = 2;
    static final int PRECISION = INTEGER_DIGITS + FRACTION_DIGITS;
    static final BigDecimal ZERO = new BigDecimal("0.00");
    private static final BigDecimal LIMIT = BigDecimal.TEN.pow(INTEGER_DIGITS);

    private Money() {
    }

    static BigDecimal amount(BigDecimal value) {
        if (value == null || value.signum() <= 0 || value.scale() > FRACTION_DIGITS || value.compareTo(LIMIT) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le montant doit être positif, avec au plus deux décimales et quinze chiffres entiers.");
        }
        return value.setScale(FRACTION_DIGITS, RoundingMode.UNNECESSARY);
    }

    static BigDecimal credit(BigDecimal balance, BigDecimal amount) {
        BigDecimal result = balance.add(amount);
        if (result.compareTo(LIMIT) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Plafond du solde dépassé.");
        }
        return result;
    }

    static BigDecimal debit(BigDecimal balance, BigDecimal amount) {
        if (balance.compareTo(amount) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Solde insuffisant.");
        }
        return balance.subtract(amount);
    }
}
