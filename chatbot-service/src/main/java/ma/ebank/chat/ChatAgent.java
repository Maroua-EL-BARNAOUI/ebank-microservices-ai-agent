package ma.ebank.chat;

import static ma.ebank.chat.ChatReply.Status.*;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Service
class ChatAgent {
    private static final Duration CONFIRMATION_TTL = Duration.ofMinutes(5);
    private static final String UNAVAILABLE = "Le modèle ou un service MCP est temporairement indisponible.";
    private static final TypeReference<Map<String, Object>> ARGUMENTS = new TypeReference<>() {};

    private final SpringAiConversation model;
    private final BankMcpClient mcp;
    private final JsonMapper json;
    private final Clock clock;
    private final Cache<String, Conversation> conversations = Caffeine.newBuilder()
            .expireAfterAccess(Duration.ofHours(1)).maximumSize(1000).build();

    @Autowired
    ChatAgent(SpringAiConversation model, BankMcpClient mcp, JsonMapper json) {
        this(model, mcp, json, Clock.systemUTC());
    }

    ChatAgent(SpringAiConversation model, BankMcpClient mcp, JsonMapper json, Clock clock) {
        this.model = model;
        this.mcp = mcp;
        this.json = json;
        this.clock = clock;
    }

    ChatReply reply(String conversationId, String message) {
        String text = message.strip();
        var conversation = conversations.get(conversationId, key -> new Conversation());
        synchronized (conversation) {
            if (text.equalsIgnoreCase("ANNULER")) {
                conversation.pending = null;
                return ChatReply.of(CANCELLED, "Aucune action ne reste en attente.");
            }
            String[] parts = text.split("\\s+", 2);
            if (parts[0].equalsIgnoreCase("CONFIRMER")) {
                return confirm(conversationId, conversation, parts.length == 2 ? parts[1] : "");
            }
            conversation.pending = null;
            return converse(conversationId, conversation, text);
        }
    }

    private ChatReply converse(String id, Conversation conversation, String text) {
        var proposed = new AtomicReference<Proposal>();
        String answer;
        try {
            List<ToolCallback> tools = Arrays.stream(BankTool.values()).map(tool -> callback(tool, proposed)).toList();
            answer = model.answer(conversation.memory.get(id), text, tools);
        } catch (RuntimeException exception) {
            return ChatReply.of(ERROR, UNAVAILABLE);
        }
        Proposal proposal = proposed.get();
        if (proposal == null) {
            if (answer == null || answer.isBlank()) {
                return ChatReply.of(ERROR, "Le modèle n'a renvoyé aucune réponse.");
            }
            remember(conversation, id, text, answer);
            return ChatReply.of(ANSWER, answer);
        }

        conversation.pending = new Pending(UUID.randomUUID(), proposal, clock.instant().plus(CONFIRMATION_TTL));
        String preview = describe(proposal);
        remember(conversation, id, text, preview + "\nEn attente d'une confirmation de l'utilisateur.");
        UUID code = conversation.pending.code();
        return new ChatReply(CONFIRMATION_REQUIRED,
                preview + "\n\nPour valider sous cinq minutes, envoie CONFIRMER " + code
                        + "\nPour annuler, envoie ANNULER.",
                code);
    }

    private ChatReply confirm(String id, Conversation conversation, String code) {
        Pending pending = conversation.pending;
        if (pending == null || !clock.instant().isBefore(pending.expiresAt())) {
            conversation.pending = null;
            return ChatReply.of(INVALID_CONFIRMATION, "Aucune action en attente ou confirmation expirée.");
        }
        if (!pending.code().toString().equalsIgnoreCase(code)) {
            return ChatReply.of(INVALID_CONFIRMATION, "Code de confirmation incorrect.");
        }
        // Le code est consommé avant le réseau. Un rejeu ne peut pas appeler l'outil une seconde fois.
        conversation.pending = null;
        ChatReply reply;
        try {
            Proposal proposal = pending.proposal();
            var result = mcp.call(proposal.tool(), proposal.arguments());
            reply = result.error()
                    ? ChatReply.of(ERROR, "Action refusée. " + result.text())
                    : ChatReply.of(EXECUTED, "Action exécutée. " + result.text());
        } catch (RuntimeException exception) {
            reply = ChatReply.of(ERROR, "Résultat indéterminé. Vérifie l'état des données ou l'historique avant toute nouvelle demande.");
        }
        remember(conversation, id, "Je confirme l'action affichée.", reply.message());
        return reply;
    }

    private ToolCallback callback(BankTool tool, AtomicReference<Proposal> proposed) {
        return new ToolCallback() {
            @Override
            public ToolDefinition getToolDefinition() {
                return mcp.definition(tool);
            }

            @Override
            public String call(String input) {
                try {
                    Map<String, Object> arguments = json.readValue(input, ARGUMENTS);
                    if (tool.mutatesData()) {
                        return propose(tool, arguments, proposed);
                    }
                    var result = mcp.call(tool, arguments);
                    return result.error() ? "Outil en erreur. " + result.text() : result.text();
                } catch (RuntimeException exception) {
                    return "L'outil n'a pas pu traiter la demande.";
                }
            }
        };
    }

    private static String propose(BankTool tool, Map<String, Object> arguments, AtomicReference<Proposal> proposed) {
        if (!arguments.keySet().equals(Set.copyOf(tool.fields)) || arguments.values().stream()
                .anyMatch(value -> !(value instanceof String) && !(value instanceof Number))) {
            return "Les paramètres de l'action sont incomplets ou invalides.";
        }
        if (!proposed.compareAndSet(null, new Proposal(tool, Map.copyOf(arguments)))) {
            return "Une autre action est déjà préparée pour ce tour.";
        }
        return "Action préparée. Elle attend la confirmation explicite de l'utilisateur.";
    }

    private String describe(Proposal proposal) {
        Map<String, Object> ordered = new LinkedHashMap<>();
        proposal.tool().fields.forEach(field -> ordered.put(field, proposal.arguments().get(field)));
        String details = ordered.entrySet().stream()
                .map(entry -> entry.getKey() + " = " + json.writeValueAsString(entry.getValue()))
                .collect(Collectors.joining("\n"));
        return proposal.tool().actionLabel + "\n" + details;
    }

    private static void remember(Conversation conversation, String id, String request, String reply) {
        conversation.memory.add(id, List.of(new UserMessage(request), new AssistantMessage(reply)));
    }

    private static final class Conversation {
        private final MessageWindowChatMemory memory = MessageWindowChatMemory.builder().maxMessages(20).build();
        private Pending pending;
    }

    private record Proposal(BankTool tool, Map<String, Object> arguments) {
    }

    private record Pending(UUID code, Proposal proposal, Instant expiresAt) {
    }
}
