package ma.ebank.chat;

import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
class TelegramBot implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(TelegramBot.class);
    private final BotSettings.Channel settings;
    private final BotMessages messages;
    private final TelegramCreditFlow credits;
    private final JsonMapper json;
    private Thread polling;

    TelegramBot(BotSettings settings, BotMessages messages, TelegramCreditFlow credits, JsonMapper json) {
        this.settings = settings.telegram();
        this.messages = messages;
        this.credits = credits;
        this.json = json;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!settings.token().isBlank()) {
            polling = Thread.ofVirtual().name("telegram-polling").start(this::poll);
        }
    }

    @PreDestroy
    void stop() {
        if (polling != null) {
            polling.interrupt();
        }
    }

    private void poll() {
        long offset = 0;
        try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build()) {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    JsonNode updates = request(http, "getUpdates",
                            Map.of("offset", offset, "timeout", 20, "allowed_updates", List.of("message")));
                    for (JsonNode update : updates) {
                        offset = Math.max(offset, update.path("update_id").asLong() + 1);
                        handle(http, update.path("message"));
                    }
                } catch (IOException | RuntimeException exception) {
                    LOG.warn("Échange Telegram indisponible. Nouvelle tentative dans cinq secondes.");
                    Thread.sleep(5000);
                }
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private void handle(HttpClient http, JsonNode message) throws IOException, InterruptedException {
        JsonNode chat = message.path("chat");
        JsonNode from = message.path("from");
        if (!"private".equals(chat.path("type").asString()) || from.path("is_bot").asBoolean(false)) {
            return;
        }
        String userId = from.path("id").asString("");
        String chatId = chat.path("id").asString("");
        String text = message.path("text").asString("");
        if (!userId.matches("[1-9][0-9]{0,19}") || text.isBlank()) {
            return;
        }
        var replies = credits.handle(userId, text).map(List::of)
                .orElseGet(() -> messages.handle(BotMessages.Platform.TELEGRAM, userId, chatId, text, 4000));
        for (String reply : replies) {
            request(http, "sendMessage", Map.of("chat_id", chatId, "text", reply));
        }
    }

    private JsonNode request(HttpClient http, String method, Map<String, Object> body)
            throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("https://api.telegram.org/bot" + settings.token() + "/" + method))
                .timeout(Duration.ofSeconds(30))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)))
                .build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        JsonNode result = json.readTree(response.body());
        if (response.statusCode() != 200 || !result.path("ok").asBoolean(false)) {
            throw new IOException("Réponse Telegram invalide.");
        }
        return result.path("result");
    }
}
