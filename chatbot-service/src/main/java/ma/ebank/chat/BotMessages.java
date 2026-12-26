package ma.ebank.chat;

import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
class BotMessages {
    enum Platform {
        TELEGRAM, DISCORD
    }

    private final ChatAgent agent;
    private final BotSettings settings;

    BotMessages(ChatAgent agent, BotSettings settings) {
        this.agent = agent;
        this.settings = settings;
    }

    boolean isAllowed(Platform platform, String userId) {
        var channel = platform == Platform.TELEGRAM ? settings.telegram() : settings.discord();
        return channel.enabled() && userId.matches("[1-9][0-9]*") && channel.allowedIds().contains(userId);
    }

    List<String> handle(Platform platform, String userId, String channelId, String text, int limit) {
        if (!isAllowed(platform, userId) || text == null || text.isBlank()) {
            return List.of();
        }
        if (text.equals("/start") || text.equals("/help")) {
            return List.of("Tu peux consulter les clients et les comptes ou demander une opération à confirmer.");
        }
        if (text.length() > 4000) {
            return List.of("Le message doit contenir au plus 4 000 caractères.");
        }
        String conversationId = platform.name() + ":" + userId + ":" + channelId;
        String reply = agent.reply(conversationId, text).message();
        List<String> parts = new ArrayList<>();
        for (int offset = 0; offset < reply.length();) {
            int end = Math.min(offset + limit, reply.length());
            if (end < reply.length() && Character.isHighSurrogate(reply.charAt(end - 1))) {
                end--;
            }
            parts.add(reply.substring(offset, end));
            offset = end;
        }
        return parts;
    }
}
