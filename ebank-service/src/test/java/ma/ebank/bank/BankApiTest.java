package ma.ebank.bank;

import static ma.ebank.bank.BankViews.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.client.circuitbreaker.CircuitBreakerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "eureka.client.enabled=false")
class BankApiTest {
    private static final HttpServer CUSTOMER_SERVER = startCustomerStub();

    @LocalServerPort
    int port;

    @Autowired
    CircuitBreakerRegistry breakers;

    @Autowired
    CircuitBreakerFactory<?, ?> breakerFactory;

    @DynamicPropertySource
    static void customerUrl(DynamicPropertyRegistry registry) {
        registry.add("CUSTOMER_SERVICE_URL", () -> "http://127.0.0.1:" + CUSTOMER_SERVER.getAddress().getPort());
    }

    @AfterAll
    static void stopCustomerStub() {
        CUSTOMER_SERVER.stop(0);
    }

    @MockitoBean
    ma.ebank.security.MachineToken lookupToken;

    @MockitoBean
    JwtDecoder decoder;

    @BeforeEach
    void setUpTokens() {
        when(lookupToken.value()).thenReturn("bank-lookup-test");
        when(decoder.decode("advisor-test")).thenReturn(Jwt.withTokenValue("advisor-test")
                .header("alg", "RS256").subject("advisor-test")
                .claim("realm_access", Map.of("roles", java.util.List.of("CONSEILLER"))).build());
        when(decoder.decode("client-test")).thenReturn(Jwt.withTokenValue("client-test")
                .header("alg", "RS256").subject("client-test")
                .claim("realm_access", Map.of("roles", java.util.List.of("CLIENT"))).build());
    }

    @Test
    void exercisesTransfersConcurrencyRollbackAndFeignFallback() throws Exception {
        RestClient api = RestClient.builder().baseUrl("http://127.0.0.1:" + port + "/api")
                .defaultHeader("Authorization", "Bearer advisor-test").build();
        AccountView source = create(api, 1);
        AccountView target = create(api, 2);
        assertThat(source.balance()).isEqualByComparingTo("0.00");
        assertThat(status(api.post().uri("/accounts").body(Map.of("customerId", 999))))
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(api.get().uri("/accounts/{id}/customer", source.id()).retrieve().body(CustomerView.class).id())
                .isEqualTo(1);
        assertThat(status(amount(api, source.id(), "credit", "-1"))).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(status(amount(api, source.id(), "debit", "0.01"))).isEqualTo(HttpStatus.CONFLICT);
        amount(api, source.id(), "credit", "100.25").retrieve().toBodilessEntity();
        assertThat(status(transfer(api, source.id(), source.id(), "1"))).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(status(transfer(api, source.id(), target.id(), "101"))).isEqualTo(HttpStatus.CONFLICT);

        TransferView transfer = transfer(api, source.id(), target.id(), "40.25").retrieve().body(TransferView.class);
        assertThat(transfer.source().balance()).isEqualByComparingTo("60.00");
        assertThat(transfer.destination().balance()).isEqualByComparingTo("40.25");
        assertThat(history(api, source.id()).items()).extracting(OperationView::type)
                .containsExactly(OperationType.TRANSFER_OUT, OperationType.CREDIT);
        assertThat(history(api, target.id()).items()).extracting(OperationView::transferId).containsExactly(transfer.id());
        assertThat(amount(api, target.id(), "debit", "0.25").retrieve().body(AccountView.class).balance())
                .isEqualByComparingTo("40.00");

        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(() -> status(amount(api, source.id(), "debit", "50")));
            var second = workers.submit(() -> status(amount(api, source.id(), "debit", "50")));
            assertThat(java.util.List.of(first.get(), second.get()))
                    .containsExactlyInAnyOrder(HttpStatus.OK, HttpStatus.CONFLICT);
        }
        assertThat(balance(api, source.id()).balance()).isEqualByComparingTo("10.00");

        AccountView full = create(api, 2);
        amount(api, full.id(), "credit", "999999999999999.99").retrieve().toBodilessEntity();
        assertThat(status(transfer(api, source.id(), full.id(), "1"))).isEqualTo(HttpStatus.CONFLICT);
        assertThat(balance(api, source.id()).balance()).isEqualByComparingTo("10.00");
        assertThat(history(api, source.id()).totalElements()).isEqualTo(3);
        assertThat(history(api, full.id()).totalElements()).isEqualTo(1);

        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port)
                .requestBuilder(java.net.http.HttpRequest.newBuilder().header("Authorization", "Bearer advisor-test"))
                .build();
        try (var mcp = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(5)).build()) {
            mcp.initialize();
            assertThat(mcp.listTools().tools()).extracting(Tool::name)
                    .containsExactlyInAnyOrder("bank_create", "bank_get", "bank_list", "bank_customer",
                            "bank_history", "bank_credit", "bank_debit", "bank_transfer");
            var read = mcp.callTool(new CallToolRequest("bank_get", Map.of("id", source.id().toString())));
            assertThat(read.isError()).isNotEqualTo(true);
            assertThat(read.content().toString()).contains(source.id().toString());

            var credit = mcp.callTool(new CallToolRequest("bank_credit",
                    Map.of("id", source.id().toString(), "amount", "0.01")));
            assertThat(credit.isError()).isNotEqualTo(true);
            assertThat(balance(api, source.id()).balance()).isEqualByComparingTo("10.01");
            var invalid = mcp.callTool(new CallToolRequest("bank_credit",
                    Map.of("id", source.id().toString(), "amount", "-1")));
            assertThat(invalid.isError()).isTrue();
        }

        CUSTOMER_SERVER.stop(0);
        for (int attempt = 0; attempt < 4; attempt++) {
            assertThat(api.get().uri("/accounts/{id}/customer", source.id())
                    .<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode()))
                    .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        }
        assertThat(breakerFactory).isNotNull();
        assertThat(breakers.getAllCircuitBreakers()).anySatisfy(breaker ->
                assertThat(breaker.getState().name()).isEqualTo("OPEN"));
        assertThat(status(api.post().uri("/accounts").body(Map.of("customerId", 1))))
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(balance(api, source.id()).balance()).isEqualByComparingTo("10.01");
    }

    private static AccountView create(RestClient api, long customerId) {
        var created = api.post().uri("/accounts").body(Map.of("customerId", customerId))
                .retrieve().toEntity(AccountView.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return created.getBody();
    }

    private static AccountView balance(RestClient api, UUID id) {
        return api.get().uri("/accounts/{id}", id).retrieve().body(AccountView.class);
    }

    private static History history(RestClient api, UUID id) {
        return api.get().uri("/accounts/{id}/operations", id).retrieve().body(History.class);
    }

    private static RestClient.RequestHeadersSpec<?> amount(RestClient api, UUID id, String type, String amount) {
        return api.post().uri("/accounts/{id}/{type}", id, type).body(Map.of("amount", new java.math.BigDecimal(amount)));
    }

    private static RestClient.RequestHeadersSpec<?> transfer(RestClient api, UUID source, UUID target, String amount) {
        return api.post().uri("/transfers").body(Map.of("sourceId", source, "destinationId", target,
                "amount", new java.math.BigDecimal(amount)));
    }

    private static org.springframework.http.HttpStatusCode status(RestClient.RequestHeadersSpec<?> request) {
        return request.exchange((sent, response) -> response.getStatusCode());
    }

    private static HttpServer startCustomerStub() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/customers/", exchange -> {
                try (exchange) {
                    if (!"Bearer bank-lookup-test".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                        exchange.sendResponseHeaders(401, -1);
                        return;
                    }
                    String id = exchange.getRequestURI().getPath().substring("/api/customers/".length());
                    if (!id.equals("1") && !id.equals("2")) {
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    byte[] payload = ("""
                            {"id":%s,"firstName":"Client","lastName":"Test","email":"client@example.test"}
                            """.formatted(id)).getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, payload.length);
                    exchange.getResponseBody().write(payload);
                }
            });
            server.start();
            return server;
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
