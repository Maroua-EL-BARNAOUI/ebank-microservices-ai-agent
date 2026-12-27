package ma.ebank.credit;

import jakarta.validation.Validator;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class CreditService {
    private final JdbcClient db;
    private final Validator validation;
    private final CreditOutbox outbox;
    private final Clock clock = Clock.systemUTC();

    CreditService(JdbcClient db, Validator validation, CreditOutbox outbox) {
        this.db = db;
        this.validation = validation;
        this.outbox = outbox;
    }

    @Transactional
    public CreditRequest submit(String client, CreditForm form, CreditRequest.Channel channel, UUID submissionId) {
        if (!validation.validate(form).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Montant ou durée invalide.");
        }
        var created = db.sql("""
                INSERT INTO credit_request (reference, client_id, amount, duration_months, channel, status, submitted_at, submission_id)
                VALUES (:reference, :client, :amount, :duration, :channel, 'PENDING', :now, :submission)
                ON CONFLICT (submission_id) DO NOTHING
                RETURNING *
                """)
                .param("reference", UUID.randomUUID()).param("client", client).param("amount", form.amount())
                .param("duration", form.durationMonths()).param("channel", channel.name())
                .param("now", OffsetDateTime.now(clock)).param("submission", submissionId)
                .query(CreditService::request).optional();
        if (created.isPresent()) {
            var credit = created.get();
            outbox.created(credit);
            return credit;
        }
        return db.sql("""
                SELECT * FROM credit_request WHERE submission_id = :submission AND client_id = :client
                    AND amount = :amount AND duration_months = :duration AND channel = :channel
                """).param("submission", submissionId).param("client", client)
                .param("amount", form.amount()).param("duration", form.durationMonths()).param("channel", channel.name())
                .query(CreditService::request).optional().orElseThrow(() ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "La confirmation a déjà été utilisée."));
    }

    List<CreditRequest> mine(String client) {
        return listMine(client, null);
    }

    List<CreditRequest> recent(String client) {
        return listMine(client, 10);
    }

    private List<CreditRequest> listMine(String client, Integer limit) {
        return db.sql("""
                SELECT * FROM credit_request WHERE client_id = :client ORDER BY submitted_at DESC, reference LIMIT :limit
                """).param("client", client).param("limit", limit).query(CreditService::request).list();
    }

    CreditRequest mine(String client, UUID reference) {
        return db.sql("SELECT * FROM credit_request WHERE client_id = :client AND reference = :reference")
                .param("client", client).param("reference", reference).query(CreditService::request).optional()
                .orElseThrow(CreditService::notFound);
    }

    List<CreditRequest> list() {
        return db.sql("SELECT * FROM credit_request ORDER BY submitted_at DESC, reference")
                .query(CreditService::request).list();
    }

    @Transactional
    public CreditRequest decide(UUID reference, Decision decision, String reason) {
        var changed = db.sql("""
                UPDATE credit_request SET status = :status, reason = :reason, decided_at = GREATEST(submitted_at, :now)
                WHERE reference = :reference AND status = 'PENDING'
                RETURNING *
                """).param("status", decision.name()).param("reason", reason.strip())
                .param("now", OffsetDateTime.now(clock)).param("reference", reference)
                .query(CreditService::request).optional();
        if (changed.isPresent()) {
            var credit = changed.get();
            outbox.decided(credit);
            return credit;
        }
        boolean exists = db.sql("SELECT EXISTS(SELECT 1 FROM credit_request WHERE reference = :reference)")
                .param("reference", reference).query(Boolean.class).single();
        if (!exists) {
            throw notFound();
        }
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette demande a déjà été traitée.");
    }

    Dashboard dashboard(LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.of(1, 1, 1) : from;
        LocalDate end = to == null ? LocalDate.of(9999, 12, 31) : to;
        if (end.isBefore(start) || start.getYear() < 1 || end.getYear() > 9999) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La période de dépôt est invalide.");
        }
        return db.sql("""
                SELECT COUNT(*) FILTER (WHERE status = 'PENDING') AS pending,
                       COUNT(*) FILTER (WHERE status = 'ACCEPTED') AS accepted,
                       COUNT(*) FILTER (WHERE status = 'REFUSED') AS refused,
                       AVG(EXTRACT(EPOCH FROM (decided_at - submitted_at)))::double precision AS average_seconds
                FROM credit_request WHERE submitted_at >= :from AND submitted_at < :until
                """).param("from", start.atStartOfDay().atOffset(ZoneOffset.UTC))
                .param("until", end.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC))
                .query((rs, row) -> new Dashboard(rs.getLong("pending"), rs.getLong("accepted"),
                        rs.getLong("refused"), rs.getObject("average_seconds", Double.class))).single();
    }

    private static CreditRequest request(ResultSet rs, int row) throws SQLException {
        var decided = rs.getObject("decided_at", OffsetDateTime.class);
        return new CreditRequest(rs.getObject("reference", UUID.class), rs.getString("client_id"),
                rs.getBigDecimal("amount"), rs.getInt("duration_months"),
                CreditRequest.Channel.valueOf(rs.getString("channel")), CreditRequest.Status.valueOf(rs.getString("status")),
                rs.getString("reason"), rs.getObject("submitted_at", OffsetDateTime.class).toInstant(),
                decided == null ? null : decided.toInstant());
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Demande introuvable.");
    }

    enum Decision { ACCEPTED, REFUSED }

    record Dashboard(long pending, long accepted, long refused, Double averageDecisionSeconds) {
    }
}
