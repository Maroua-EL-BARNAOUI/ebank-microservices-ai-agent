package ma.ebank.credit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import java.net.http.HttpRequest;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;

@EnabledIfEnvironmentVariable(named = "CREDIT_TEST_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "ebank.outbox.enabled=false"})
class CreditApiTest {
    private static final String SCHEMA = "credit_test_" + UUID.randomUUID().toString().replace("-", "");

    @LocalServerPort
    int port;

    @MockitoBean
    JwtDecoder decoder;

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        String url = System.getenv("CREDIT_TEST_DB_URL");
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=" + SCHEMA);
        properties.add("spring.flyway.default-schema", () -> SCHEMA);
    }

    @Autowired
    JdbcClient db;

    @BeforeEach
    void setup() {
        token("client-a", "CLIENT");
        token("client-b", "CLIENT");
        token("advisor", "CONSEILLER");
        token("bot", "BANK_BOT");
        db.sql("DELETE FROM credit_outbox").update();
        db.sql("DELETE FROM credit_request").update();
        db.sql("DELETE FROM telegram_link").update();
    }

    @Test
    void issuesAndRotatesCodesOnlyForAuthenticatedClients() {
        var client = client("client-a");
        String route = "/api/credits/telegram-link";
        assertThat(status(client(null).post().uri(route))).isEqualTo(401);
        assertThat(status(client("advisor").post().uri(route))).isEqualTo(403);
        assertThat(client.get().uri(route).retrieve().body(TelegramLinkController.LinkStatus.class).linked()).isFalse();
        var first = client.post().uri(route).retrieve().toEntity(TelegramLinks.LinkCode.class);
        var second = client.post().uri(route).retrieve().body(TelegramLinks.LinkCode.class);
        assertThat(first.getHeaders().getCacheControl()).contains("no-store");
        assertThat(first.getBody().code()).isNotEqualTo(second.code());
        assertThat(second.expiresAt()).isAfter(java.time.OffsetDateTime.now());
    }

    @Test
    void scopesCreditAndDecidesItOnlyOnce() throws Exception {
        var alice = client("client-a");
        var bob = client("client-b");
        var advisor = client("advisor");
        assertThat(status(client(null).get().uri("/api/credits/mine"))).isEqualTo(401);
        assertThat(status(alice.get().uri("/api/advisor/credits/dashboard"))).isEqualTo(403);
        assertThat(status(alice.post().uri("/api/credits").body(
                Map.of("amount", 123.45, "durationMonths", 12, "clientId", "client-b")))).isEqualTo(400);
        assertThat(status(alice.post().uri("/api/credits").body(
                Map.of("amount", 0, "durationMonths", 361)))).isEqualTo(400);
        assertThat(status(alice.post().uri("/api/credits").body(
                Map.of("amount", 123.45, "durationMonths", 12.5)))).isEqualTo(400);

        var request = alice.post().uri("/api/credits").body(Map.of("amount", 123.45, "durationMonths", 12))
                .retrieve().body(CreditRequest.class);
        assertThat(request.clientId()).isEqualTo("client-a");
        assertThat(request.channel()).isEqualTo(CreditRequest.Channel.ANGULAR);
        assertThat(request.status()).isEqualTo(CreditRequest.Status.PENDING);
        String decision = "/api/advisor/credits/" + request.reference() + "/decision";
        assertThat(status(bob.get().uri("/api/credits/mine/{id}", request.reference()))).isEqualTo(404);
        assertThat(bob.get().uri("/api/credits/mine").retrieve().body(CreditRequest[].class)).isEmpty();
        assertThat(status(alice.post().uri(decision).body(Map.of("decision", "ACCEPTED", "reason", "Test")))).isEqualTo(403);
        assertThat(status(advisor.post().uri(decision).body(Map.of("decision", "ACCEPTED", "reason", "  ")))).isEqualTo(400);

        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> status(advisor.post().uri(decision)
                    .body(Map.of("decision", "ACCEPTED", "reason", "Dossier complet"))));
            var second = workers.submit(() -> status(advisor.post().uri(decision)
                    .body(Map.of("decision", "REFUSED", "reason", "Pièces manquantes"))));
            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(200, 409);
        }
        var decided = alice.get().uri("/api/credits/mine/{id}", request.reference()).retrieve().body(CreditRequest.class);
        assertThat(decided.decidedAt()).isAfterOrEqualTo(decided.submittedAt());
        assertThat(decided.reason()).isNotBlank();
        var dashboard = advisor.get().uri("/api/advisor/credits/dashboard").retrieve().body(CreditService.Dashboard.class);
        assertThat(dashboard.accepted() + dashboard.refused()).isEqualTo(1);
        assertThat(dashboard.averageDecisionSeconds()).isNotNegative();
        var empty = advisor.get().uri("/api/advisor/credits/dashboard?from=2000-01-01&to=2000-01-02")
                .retrieve().body(CreditService.Dashboard.class);
        assertThat(empty).isEqualTo(new CreditService.Dashboard(0, 0, 0, null));
    }

    @Test
    void linksAndSubmitsViaAuthenticatedMcpWithoutDuplicateCredit() throws Exception {
        var alice = client("client-a");
        var bot = client("bot");
        String link = "/api/credits/telegram-link";
        String redeem = "/internal/telegram/link";
        var old = alice.post().uri(link).retrieve().body(TelegramLinks.LinkCode.class);
        var active = alice.post().uri(link).retrieve().body(TelegramLinks.LinkCode.class);
        var params = Map.of("code", active.code(), "telegramId", "12345");
        assertThat(status(alice.post().uri(redeem).body(params))).isEqualTo(403);
        assertThat(status(bot.post().uri(redeem).body(Map.of("code", old.code(), "telegramId", "12345")))).isEqualTo(400);
        assertThat(status(bot.post().uri(redeem).body(params))).isEqualTo(204);
        assertThat(status(bot.post().uri(redeem).body(params))).isEqualTo(400);
        assertThat(status(alice.post().uri(link))).isEqualTo(409);
        assertThat(status(client("client-a").post().uri("/mcp"))).isEqualTo(403);

        alice.post().uri("/api/credits").body(Map.of("amount", 6000, "durationMonths", 12))
                .retrieve().toBodilessEntity();
        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port)
                .requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer bot")).build();
        try (var mcp = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(10)).build()) {
            mcp.initialize();
            var id = UUID.randomUUID().toString();
            var valid = Map.<String, Object>of("telegramId", "12345", "amount", "8000.50", "durationMonths", 24,
                    "submissionId", id);
            var unlinked = Map.<String, Object>of("telegramId", "777777", "amount", "8000.50", "durationMonths", 24,
                    "submissionId", id);
            var invalid = Map.<String, Object>of("telegramId", "12345", "amount", "0.00", "durationMonths", 24,
                    "submissionId", id);
            assertThat(mcp.callTool(new CallToolRequest("credit_submit_telegram", unlinked)).isError()).isTrue();
            assertThat(mcp.callTool(new CallToolRequest("credit_submit_telegram", invalid)).isError()).isTrue();
            var first = mcp.callTool(new CallToolRequest("credit_submit_telegram", valid));
            var replay = mcp.callTool(new CallToolRequest("credit_submit_telegram", valid));
            assertThat(first.isError()).isNotEqualTo(true);
            assertThat(first.structuredContent()).isNotNull().isEqualTo(replay.structuredContent());
            var tracked = mcp.callTool(new CallToolRequest("credit_status_telegram", Map.of("telegramId", "12345")));
            assertThat(tracked.isError()).isNotEqualTo(true);
            assertThat(tracked.structuredContent().toString()).contains("PENDING");
            var other = client("client-b").post().uri(link).retrieve().body(TelegramLinks.LinkCode.class);
            assertThat(status(bot.post().uri(redeem).body(Map.of("code", other.code(), "telegramId", "67890")))).isEqualTo(204);
            var ref = ((Map<?, ?>) first.structuredContent()).get("reference").toString();
            var foreign = mcp.callTool(new CallToolRequest("credit_status_telegram",
                    Map.of("telegramId", "67890", "reference", ref)));
            assertThat(foreign.isError()).isTrue();
            var own = mcp.callTool(new CallToolRequest("credit_status_telegram",
                    Map.of("telegramId", "12345", "reference", ref)));
            assertThat(own.isError()).isNotEqualTo(true);
            assertThat(own.structuredContent().toString()).contains(ref);
        }

        var requests = alice.get().uri("/api/credits/mine").retrieve().body(CreditRequest[].class);
        assertThat(requests).extracting(CreditRequest::channel)
                .containsExactlyInAnyOrder(CreditRequest.Channel.ANGULAR, CreditRequest.Channel.TELEGRAM);
        var telegram = List.of(requests).stream().filter(row -> row.channel() == CreditRequest.Channel.TELEGRAM)
                .findFirst().orElseThrow();
        var advisor = client("advisor");
        assertThat(advisor.get().uri("/api/advisor/credits").retrieve().body(CreditRequest[].class)).hasSize(2);
        assertThat(status(advisor.post().uri("/api/advisor/credits/{reference}/decision", telegram.reference())
                .body(Map.of("decision", "ACCEPTED", "reason", "Dossier Telegram vérifié")))).isEqualTo(200);
        var updated = alice.get().uri("/api/credits/mine/{reference}", telegram.reference())
                .retrieve().body(CreditRequest.class);
        assertThat(updated.status()).isEqualTo(CreditRequest.Status.ACCEPTED);
        var dashboard = advisor.get().uri("/api/advisor/credits/dashboard").retrieve().body(CreditService.Dashboard.class);
        assertThat(dashboard.accepted()).isEqualTo(1);
        assertThat(dashboard.pending()).isEqualTo(1);
        assertThat(db.sql("SELECT event_type FROM credit_outbox ORDER BY seq").query(String.class).list())
                .containsExactly("CREDIT_CREATED", "CREDIT_CREATED", "CREDIT_DECIDED");
    }

    private void token(String subject, String role) {
        when(decoder.decode(subject)).thenReturn(Jwt.withTokenValue(subject)
                .header("alg", "RS256").subject(subject).claim("realm_access", Map.of("roles", List.of(role))).build());
    }

    private RestClient client(String subject) {
        var builder = RestClient.builder().baseUrl("http://127.0.0.1:" + port);
        if (subject != null) {
            builder.defaultHeaders(headers -> headers.setBearerAuth(subject));
        }
        return builder.build();
    }

    private static int status(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((sent, response) -> response.getStatusCode().value());
    }
}
