package ma.ebank.chat;

import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ma.ebank.security.MachineToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

@Component
class TelegramCredit {
    private final RestClient links;
    private final McpSyncClient mcp;
    private final JsonMapper json;

    TelegramCredit(@Value("${CREDIT_SERVICE_URL:http://127.0.0.1:8084}") String baseUrl,
            MachineToken token, List<McpSyncClient> clients, JsonMapper json) {
        this.links = RestClient.builder().baseUrl(baseUrl)
                .defaultHeaders(headers -> headers.setCacheControl("no-store"))
                .requestInterceptor((request, body, execution) -> {
                    request.getHeaders().setBearerAuth(token.value());
                    return execution.execute(request, body);
                }).build();
        this.mcp = clients.stream().filter(client -> "credit-service".equals(client.getServerInfo().name()))
                .findFirst().orElseThrow(() -> new IllegalStateException("Serveur MCP de crédit absent."));
        this.json = json;
    }

    boolean linked(String telegramId) {
        var response = links.get().uri("/internal/telegram/{id}", telegramId).retrieve().body(LinkStatus.class);
        return response != null && response.linked();
    }

    void link(String telegramId, UUID code) {
        links.post().uri("/internal/telegram/link").body(Map.of("telegramId", telegramId, "code", code))
                .retrieve().toBodilessEntity();
    }

    UUID submit(String telegramId, UUID submissionId, BigDecimal amount, int duration) {
        var result = mcp.callTool(new CallToolRequest("credit_submit_telegram", Map.of(
                "telegramId", telegramId, "submissionId", submissionId.toString(),
                "amount", amount.toPlainString(), "durationMonths", duration)));
        if (Boolean.TRUE.equals(result.isError()) || result.structuredContent() == null) {
            throw new IllegalStateException("Le service MCP de crédit n'a pas confirmé le dépôt.");
        }
        return json.convertValue(result.structuredContent(), Receipt.class).reference();
    }

    List<CreditStatus> status(String telegramId, UUID reference) {
        var arguments = new java.util.HashMap<String, Object>();
        arguments.put("telegramId", telegramId);
        if (reference != null) {
            arguments.put("reference", reference.toString());
        }
        var result = mcp.callTool(new CallToolRequest("credit_status_telegram", arguments));
        if (Boolean.TRUE.equals(result.isError()) || result.structuredContent() == null) {
            throw new IllegalStateException("Statut MCP indisponible.");
        }
        return json.convertValue(result.structuredContent(), Tracking.class).requests();
    }

    record Tracking(List<CreditStatus> requests) {
    }

    record CreditStatus(UUID reference, Status status) {
    }

    enum Status {
        PENDING("En attente"), ACCEPTED("Acceptée"), REFUSED("Refusée");

        final String label;

        Status(String label) {
            this.label = label;
        }
    }

    record LinkStatus(boolean linked) {
    }

    record Receipt(UUID reference) {
    }
}
