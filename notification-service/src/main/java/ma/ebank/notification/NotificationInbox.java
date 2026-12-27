package ma.ebank.notification;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
class NotificationInbox {
    private final JdbcClient db;
    private final JsonMapper json;

    NotificationInbox(JdbcClient db, JsonMapper json) {
        this.db = db;
        this.json = json;
    }

    @KafkaListener(topics = "${ebank.credit-topic}")
    @Transactional
    public void receive(ConsumerRecord<String, String> record) {
        var event = json.readValue(record.value(), CreditEvent.class);
        if (event.type() == EventType.CREDIT_CREATED) {
            return;
        }
        if (event.eventId() == null || event.reference() == null || !event.reference().toString().equals(record.key())
                || event.type() != EventType.CREDIT_DECIDED || event.clientId() == null || event.clientId().isBlank()
                || event.status() == null || event.status() == Status.PENDING
                || event.reason() == null || event.occurredAt() == null) {
            throw new IllegalArgumentException("Événement de décision invalide");
        }
        db.sql("""
                INSERT INTO credit_notification (event_id, reference, client_id, status, reason, decided_at)
                VALUES (:id, :reference, :client, :status, :reason, :decided)
                ON CONFLICT (event_id) DO NOTHING
                """).param("id", event.eventId()).param("reference", event.reference()).param("client", event.clientId())
                .param("status", event.status().name()).param("reason", event.reason())
                .param("decided", event.occurredAt().atOffset(ZoneOffset.UTC)).update();
    }

    List<Notification> forClient(String subject) {
        return db.sql("""
                SELECT reference, status, reason, decided_at FROM credit_notification
                WHERE client_id = :client ORDER BY decided_at DESC, event_id
                """).param("client", subject).query((rs, row) ->
                new Notification(rs.getObject("reference", UUID.class), Status.valueOf(rs.getString("status")),
                        rs.getString("reason"), rs.getObject("decided_at", OffsetDateTime.class).toInstant())).list();
    }

    record Notification(UUID reference, Status status, String reason, Instant decidedAt) {
    }

    enum Status { PENDING, ACCEPTED, REFUSED }

    private enum EventType { CREDIT_CREATED, CREDIT_DECIDED }

    private record CreditEvent(UUID eventId, EventType type, UUID reference, String clientId, Status status,
                               String reason, Instant occurredAt) {
    }
}
