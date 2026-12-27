package ma.ebank.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class TelegramCreditFlowTest {
    private static final String CLIENT = "12345";
    private static final BigDecimal AMOUNT = new BigDecimal("1250.50");
    private final TelegramCredit credit = mock(TelegramCredit.class);
    private final Clock clock = mock(Clock.class);
    private final TelegramCreditFlow flow = new TelegramCreditFlow(credit, clock);

    @BeforeEach
    void configure() {
        when(clock.instant()).thenReturn(Instant.EPOCH);
        when(credit.linked(CLIENT)).thenReturn(true);
    }

    @Test
    void stopsUnlinkedCancelledAndExpiredRequestsBeforeMcp() {
        assertThat(flow.handle("999", "/credit")).hasValueSatisfying(reply -> assertThat(reply).contains("Associez"));
        var cancelled = prepare();
        assertThat(flow.handle(CLIENT, "/annuler")).contains("Demande annulée.");
        assertThat(flow.handle(CLIENT, "CONFIRMER " + cancelled)).isEmpty();
        var expired = prepare();
        when(clock.instant()).thenReturn(Instant.EPOCH.plusSeconds(300));
        assertThat(flow.handle(CLIENT, "CONFIRMER " + expired))
                .hasValueSatisfying(reply -> assertThat(reply).contains("expiré"));
        verify(credit, never()).submit(any(), any(), any(), anyInt());
    }

    @Test
    void aConfirmedDepositRunsOnceAndRetriesReturnTheReference() throws Exception {
        UUID code = prepare();
        UUID reference = UUID.randomUUID();
        when(credit.submit(CLIENT, code, AMOUNT, 24)).thenReturn(reference);
        String confirm = "CONFIRMER " + code;
        assertThat(flow.handle("999", confirm)).isEmpty();
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> flow.handle(CLIENT, confirm).orElseThrow());
            var second = workers.submit(() -> flow.handle(CLIENT, confirm).orElseThrow());
            assertThat(first.get()).contains(reference.toString());
            assertThat(second.get()).contains(reference.toString());
        }
        verify(credit).submit(eq(CLIENT), eq(code), eq(AMOUNT), eq(24));
    }

    @Test
    void retainsTheSameSubmissionIdIfTheResponseIsLost() {
        UUID code = prepare();
        var reference = UUID.randomUUID();
        when(credit.submit(CLIENT, code, AMOUNT, 24))
                .thenThrow(new IllegalStateException()).thenReturn(reference);
        assertThat(flow.handle(CLIENT, "CONFIRMER " + code))
                .hasValueSatisfying(reply -> assertThat(reply).contains("même code"));
        assertThat(flow.handle(CLIENT, "CONFIRMER " + code))
                .hasValueSatisfying(reply -> assertThat(reply).contains(reference.toString()));
    }

    @Test
    void statusUsesTheVerifiedTelegramConversationWithoutSubmittingARequest() {
        UUID reference = UUID.randomUUID();
        when(credit.status(CLIENT, reference)).thenReturn(java.util.List.of(
                new TelegramCredit.CreditStatus(reference, TelegramCredit.Status.ACCEPTED)));
        assertThat(flow.handle(CLIENT, "/statut " + reference))
                .contains(reference + " · Acceptée");
        assertThat(flow.handle("999", "/statut " + reference))
                .hasValueSatisfying(reply -> assertThat(reply).contains("Associez"));
        verify(credit, never()).status("999", reference);
        verify(credit, never()).submit(any(), any(), any(), anyInt());
    }

    private UUID prepare() {
        flow.handle(CLIENT, "/credit");
        flow.handle(CLIENT, "1250,50");
        var recap = flow.handle(CLIENT, "24").orElseThrow();
        assertThat(recap).contains("1250.50", "24 mois");
        var matcher = Pattern.compile("CONFIRMER ([0-9a-f-]{36})").matcher(recap);
        assertThat(matcher.find()).isTrue();
        return UUID.fromString(matcher.group(1));
    }
}
