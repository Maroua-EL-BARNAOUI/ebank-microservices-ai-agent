package ma.ebank.credit;

import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
class CreditOutbox {
    private final JdbcClient db;
    private final JsonMapper json;

    CreditOutbox(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    void created(CreditRequest credit) {
        record(credit, EventType.CREDIT_CREATED, credit.submittedAt());
    }

    void decided(CreditRequest credit) {
        record(credit, EventType.CREDIT_DECIDED, credit.decidedAt());
    }

    private void record(CreditRequest request, EventType type, Instant occurredAt) {
        var event = new Event(UUID.randomUUID(), type, request.reference(), request.clientId(),
                request.status(), request.reason(), occurredAt);
        db.sql("""
                INSERT INTO credit_outbox (event_id, reference, event_type, payload)
                VALUES (:id, :reference, :type, :payload)
                """).param("id", event.eventId()).param("reference", event.reference()).param("type", type.name())
                .param("payload", json.writeValueAsString(event)).update();
    }

    private enum EventType { CREDIT_CREATED, CREDIT_DECIDED }

    private record Event(UUID eventId, EventType type, UUID reference, String clientId, CreditRequest.Status status,
                         String reason, Instant occurredAt) {
    }
}
