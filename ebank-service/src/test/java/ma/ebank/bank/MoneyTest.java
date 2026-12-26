package ma.ebank.bank;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.server.ResponseStatusException;

class MoneyTest {
    @ParameterizedTest
    @ValueSource(strings = {"-0.01", "0", "0.001", "1000000000000000"})
    void rejectsInvalidAmounts(String value) {
        assertThatThrownBy(() -> Money.amount(new BigDecimal(value)))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400");
    }

    @Test
    void usesExactDecimalArithmetic() {
        var amount = Money.amount(new BigDecimal("0.10"));
        assertThat(Money.credit(new BigDecimal("0.20"), amount)).isEqualTo(new BigDecimal("0.30"));
        assertThat(Money.debit(amount, amount)).isEqualTo(Money.ZERO);
        assertThatThrownBy(() -> Money.debit(Money.ZERO, amount))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("Solde insuffisant");
    }
}
