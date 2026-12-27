package ma.ebank.credit;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

record CreditForm(@NotNull @DecimalMin("0.01") @Digits(integer = 9, fraction = 2) BigDecimal amount,
                  @NotNull @Min(1) @Max(360) Integer durationMonths) {
}
