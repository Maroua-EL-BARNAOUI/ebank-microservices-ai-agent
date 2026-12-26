package ma.ebank.bank;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

final class BankInputs {
    private BankInputs() {
    }

    record CreateAccount(@Positive long customerId) {
    }

    record Amount(@NotNull @Positive
                  @Digits(integer = Money.INTEGER_DIGITS, fraction = Money.FRACTION_DIGITS) BigDecimal amount) {
    }

    record Transfer(@NotNull UUID sourceId, @NotNull UUID destinationId,
                    @NotNull @Positive
                    @Digits(integer = Money.INTEGER_DIGITS, fraction = Money.FRACTION_DIGITS) BigDecimal amount) {
    }
}
