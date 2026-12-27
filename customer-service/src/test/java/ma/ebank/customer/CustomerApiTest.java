package ma.ebank.customer;

import static org.assertj.core.api.Assertions.assertThat;

import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false", "spring.profiles.active=demo"})
class CustomerApiTest {
    @LocalServerPort
    int port;

    @MockitoBean
    JwtDecoder decoder;

    @BeforeEach
    void setUpTokens() {
        when(decoder.decode("advisor-test")).thenReturn(Jwt.withTokenValue("advisor-test")
                .header("alg", "RS256").subject("advisor-test")
                .claim("realm_access", Map.of("roles", java.util.List.of("CONSEILLER"))).build());
        when(decoder.decode("client-test")).thenReturn(Jwt.withTokenValue("client-test")
                .header("alg", "RS256").subject("client-test")
                .claim("realm_access", Map.of("roles", java.util.List.of("CLIENT"))).build());
    }

    @Test
    void usesTheMcpClientToListReadAndModifyCustomers() {
        var transport = HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port)
                .requestBuilder(java.net.http.HttpRequest.newBuilder().header("Authorization", "Bearer advisor-test"))
                .build();
        try (var mcp = McpClient.sync(transport).requestTimeout(Duration.ofSeconds(5)).build()) {
            mcp.initialize();
            assertThat(mcp.listTools().tools()).extracting(Tool::name)
                    .containsExactlyInAnyOrder("customer_list", "customer_get", "customer_create",
                            "customer_update", "customer_delete");
            var listed = mcp.callTool(new CallToolRequest("customer_list", Map.of()));
            assertThat(listed.isError()).isNotEqualTo(true);
            assertThat(listed.content().toString()).contains("lina@example.test");

            var created = mcp.callTool(new CallToolRequest("customer_create",
                    Map.of("firstName", "Samir", "lastName", "Amrani", "email", "mcp@example.test")));
            assertThat(created.isError()).isNotEqualTo(true);
            assertThat(created.content().toString()).contains("mcp@example.test");

            var invalid = mcp.callTool(new CallToolRequest("customer_create",
                    Map.of("firstName", "Samir", "lastName", "Amrani", "email", "incorrect")));
            assertThat(invalid.isError()).isTrue();
        }
    }

    @Test
    void deniesAnonymousRequestsAndClientsOnLegacyApisAndMcp() {
        RestClient api = RestClient.create("http://127.0.0.1:" + port);
        assertThat(api.get().uri("/api/customers")
                .<Integer>exchange((request, response) -> response.getStatusCode().value())).isEqualTo(401);
        assertThat(api.get().uri("/api/customers").header("Authorization", "Bearer client-test")
                .<Integer>exchange((request, response) -> response.getStatusCode().value())).isEqualTo(403);
        assertThat(api.post().uri("/mcp").header("Authorization", "Bearer client-test")
                .<Integer>exchange((request, response) -> response.getStatusCode().value())).isEqualTo(403);
    }

    @Test
    void servesDemoDataAndValidatesTheCrud() {
        RestClient api = RestClient.builder().baseUrl("http://127.0.0.1:" + port + "/api/customers")
                .defaultHeader("Authorization", "Bearer advisor-test").build();
        assertThat(api.get().retrieve().body(CustomerView[].class))
                .extracting(CustomerView::email).contains("lina@example.test", "yassine@example.test");

        var input = new CustomerInput("Nora", "Alaoui", "Nora@example.test");
        var created = api.post().body(input).retrieve().toEntity(CustomerView.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        var customer = created.getBody();
        assertThat(customer.email()).isEqualTo("nora@example.test");
        String path = "/" + customer.id();
        assertThat(api.get().uri(path).retrieve().body(CustomerView.class)).isEqualTo(customer);

        assertThat(api.post().body(new CustomerInput("", "Alaoui", "incorrect"))
                .<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode())).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.post().body(input).<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode()))
                .isEqualTo(HttpStatus.CONFLICT);

        var updated = api.put().uri(path).body(new CustomerInput("Nora", "Amrani", input.email()))
                .retrieve().body(CustomerView.class);
        assertThat(updated.lastName()).isEqualTo("Amrani");
        assertThat(api.delete().uri(path).retrieve().toBodilessEntity().getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(api.get().uri(path).<org.springframework.http.HttpStatusCode>exchange((request, response) -> response.getStatusCode()))
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
