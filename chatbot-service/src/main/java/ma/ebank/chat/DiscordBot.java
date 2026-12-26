package ma.ebank.chat;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
class DiscordBot extends ListenerAdapter implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(DiscordBot.class);
    private final BotSettings.Channel settings;
    private final BotMessages messages;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private JDA connection;

    DiscordBot(BotSettings settings, BotMessages messages) {
        this.settings = settings.discord();
        this.messages = messages;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (settings.enabled()) {
            try {
                connection = JDABuilder.createLight(settings.token(), GatewayIntent.DIRECT_MESSAGES)
                        .addEventListeners(this).build();
            } catch (RuntimeException exception) {
                LOG.warn("Connexion Discord impossible. Vérifie la configuration du bot.");
            }
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        String userId = event.getAuthor().getId();
        if (!event.isFromType(ChannelType.PRIVATE) || event.getAuthor().isBot()
                || !messages.isAllowed(BotMessages.Platform.DISCORD, userId)) {
            return;
        }
        workers.submit(() -> respond(event, userId));
    }

    private void respond(MessageReceivedEvent event, String userId) {
        try {
            var channel = event.getChannel();
            for (String reply : messages.handle(BotMessages.Platform.DISCORD, userId, channel.getId(),
                    event.getMessage().getContentRaw(), 2000)) {
                channel.sendMessage(reply).setAllowedMentions(List.of()).complete();
            }
        } catch (RuntimeException exception) {
            LOG.warn("La réponse Discord n'a pas pu être envoyée.");
        }
    }

    @PreDestroy
    void stop() {
        workers.shutdownNow();
        if (connection != null) {
            connection.shutdownNow();
        }
    }
}
