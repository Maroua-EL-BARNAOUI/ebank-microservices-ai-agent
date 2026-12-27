package ma.ebank.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.NewTopic;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@EnabledIfEnvironmentVariable(named = "NOTIFICATION_TEST_DB_URL", matches = ".+")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"eureka.client.enabled=false"})
class NotificationApiTest {
    private static final String RUN_ID = UUID.randomUUID().toString().replace("-", "");

    @LocalServerPort
    int port;

    @Value("${ebank.credit-topic}")
    String topic;

    @Autowired
    KafkaTemplate<String, String> kafka;

    @Autowired
    JsonMapper json;

    @MockitoBean
    JwtDecoder decoder;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry properties) {
        String schema = "notification_test_" + RUN_ID;
        String url = System.getenv("NOTIFICATION_TEST_DB_URL");
        properties.add("spring.datasource.url", () -> url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema);
        properties.add("spring.flyway.default-schema", () -> schema);
        properties.add("ebank.credit-topic", () -> "ebank.credit.test." + RUN_ID);
        properties.add("spring.kafka.consumer.group-id", () -> "ebank-notification-test-" + RUN_ID);
    }

    @Test
    void consumesOnlyDecisionsAndKeepsOneNotificationPerEvent() throws Exception {
        token("owner", "CLIENT");
        token("other", "CLIENT");
        token("advisor", "CONSEILLER");
        UUID reference = UUID.randomUUID();
        UUID sentinel = UUID.randomUUID();
        send(reference, UUID.randomUUID(), "CREDIT_CREATED", "PENDING");
        UUID eventId = UUID.randomUUID();
        send(reference, eventId, "CREDIT_DECIDED", "REFUSED");
        send(reference, eventId, "CREDIT_DECIDED", "REFUSED");
        // Publier ensuite une deuxième décision sur la même partition pour prouver la consommation du rejeu.
        send(sentinel, UUID.randomUUID(), "CREDIT_DECIDED", "ACCEPTED");
        Awaitility.await().atMost(java.time.Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(request("owner").retrieve().body(NotificationInbox.Notification[].class))
                        .extracting(NotificationInbox.Notification::reference)
                        .containsExactlyInAnyOrder(reference, sentinel));
        assertThat(request("other").retrieve().body(NotificationInbox.Notification[].class)).isEmpty();
        assertThat(request("advisor").<Integer>exchange((request, response) -> response.getStatusCode().value()))
                .isEqualTo(403);
    }

    private void send(UUID key, UUID eventId, String type, String status) throws Exception {
        String payload = json.writeValueAsString(Map.of("reference", key, "eventId", eventId,
                "type", type, "clientId", "owner", "status", status, "reason", "Dossier fictif",
                "occurredAt", Instant.now()));
        kafka.send(topic, key.toString(), payload).get(10, TimeUnit.SECONDS);
    }

    private RestClient.RequestHeadersSpec<?> request(String subject) {
        return RestClient.create("http://127.0.0.1:" + port).get().uri("/api/notifications")
                .headers(headers -> headers.setBearerAuth(subject));
    }

    private void token(String subject, String role) {
        when(decoder.decode(subject)).thenReturn(Jwt.withTokenValue(subject).header("alg", "RS256")
                .subject(subject).claim("realm_access", Map.of("roles", List.of(role))).build());
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Topics {
        @Bean
        NewTopic testTopic(@Value("${ebank.credit-topic}") String topic) {
            return TopicBuilder.name(topic).partitions(1).replicas(1).build();
        }
    }
}
