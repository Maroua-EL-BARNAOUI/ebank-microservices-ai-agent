package ma.ebank.credit;

import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@ConditionalOnProperty(name = "ebank.outbox.enabled", matchIfMissing = true)
class OutboxPublisher {
    private static final Logger LOG = LoggerFactory.getLogger(OutboxPublisher.class);
    private final JdbcClient db;
    private final KafkaTemplate<String, String> kafka;
    private final TransactionTemplate transactions;
    private final String topic;

    OutboxPublisher(JdbcClient db, KafkaTemplate<String, String> kafka, TransactionTemplate transactions,
            @Value("${ebank.credit-topic}") String topic) {
        this.db = db;
        this.kafka = kafka;
        this.transactions = transactions;
        this.topic = topic;
    }

    @Scheduled(fixedDelayString = "${ebank.outbox.interval:2000}")
    void publishPending() {
        try {
            for (int batch = 0; batch < 25; batch++) {
                if (!Boolean.TRUE.equals(transactions.execute(status -> publishOne()))) {
                    return;
                }
            }
        } catch (RuntimeException failure) {
            LOG.warn("Publication Kafka différée. L’événement reste dans la boîte d’envoi.");
        }
    }

    private boolean publishOne() {
        var item = db.sql("""
                SELECT candidate.seq, candidate.reference, candidate.payload
                FROM credit_outbox candidate
                WHERE candidate.published_at IS NULL
                    AND NOT EXISTS (
                        SELECT 1 FROM credit_outbox earlier
                        WHERE earlier.reference = candidate.reference
                            AND earlier.seq < candidate.seq AND earlier.published_at IS NULL
                    )
                ORDER BY candidate.seq LIMIT 1
                FOR UPDATE OF candidate SKIP LOCKED
                """).query((rs, row) -> new Pending(rs.getLong("seq"),
                        rs.getObject("reference", UUID.class), rs.getString("payload"))).optional();
        if (item.isEmpty()) {
            return false;
        }
        var event = item.get();
        try {
            kafka.send(topic, event.reference().toString(), event.payload()).get(12, TimeUnit.SECONDS);
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Publication Kafka interrompue", failure);
        } catch (ExecutionException | TimeoutException failure) {
            throw new IllegalStateException("Kafka n’a pas confirmé la publication", failure);
        }
        db.sql("UPDATE credit_outbox SET published_at = CURRENT_TIMESTAMP WHERE seq = :seq")
                .param("seq", event.sequence()).update();
        return true;
    }

    private record Pending(long sequence, UUID reference, String payload) {
    }
}
