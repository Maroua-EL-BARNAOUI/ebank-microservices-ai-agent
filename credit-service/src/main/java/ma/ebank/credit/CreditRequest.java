package ma.ebank.credit;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

record CreditRequest(UUID reference, String clientId, BigDecimal amount, int durationMonths, Channel channel,
                     Status status, String reason, Instant submittedAt, Instant decidedAt) {
    enum Channel { ANGULAR, TELEGRAM }

    enum Status { PENDING, ACCEPTED, REFUSED }
}
