package ma.ebank.chat;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("bots")
record BotSettings(Channel telegram, Channel discord) {
    record Channel(String token, Set<String> allowedIds) {
        Channel {
            token = token == null ? "" : token.strip();
            allowedIds = allowedIds == null ? Set.of() : Set.copyOf(allowedIds);
        }

        boolean enabled() {
            return !token.isBlank() && allowedIds.stream().anyMatch(id -> id.matches("[1-9][0-9]*"));
        }

        @Override
        public String toString() {
            return "Channel[allowedIdsCount=" + allowedIds.size() + "]";
        }
    }
}
