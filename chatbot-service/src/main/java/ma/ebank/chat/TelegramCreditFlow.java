package ma.ebank.chat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientResponseException;

@Component
class TelegramCreditFlow {
    private static final Duration TIME_LIMIT = Duration.ofMinutes(5);
    private static final String LINK_FIRST = "Associez d’abord votre compte dans E-Bank, onglet Telegram.";
    private final TelegramCredit credit;
    private final Clock clock;
    private final Cache<String, Conversation> conversations = Caffeine.newBuilder()
            .maximumSize(2_000).expireAfterAccess(TIME_LIMIT.multipliedBy(2)).build();

    @Autowired
    TelegramCreditFlow(TelegramCredit credit) {
        this(credit, Clock.systemUTC());
    }

    TelegramCreditFlow(TelegramCredit credit, Clock clock) {
        this.credit = credit;
        this.clock = clock;
    }

    Optional<String> handle(String telegramId, String message) {
        String text = message.strip();
        String[] parts = text.split("\\s+", 2);
        String command = parts[0].toLowerCase(Locale.ROOT);
        if (command.equals("/lier")) {
            return Optional.of(link(telegramId, parts.length == 2 ? parts[1] : ""));
        }
        if (command.equals("/statut")) {
            return Optional.of(status(telegramId, parts.length == 2 ? parts[1].strip() : ""));
        }
        if (command.equals("/start") || command.equals("/help")) {
            return Optional.of("Associez votre compte avec /lier CODE. Envoyez /credit pour déposer une demande ou /statut pour suivre vos demandes.");
        }
        var conversation = conversations.getIfPresent(telegramId);
        if (command.equals("/credit")) {
            conversation = conversations.get(telegramId, key -> new Conversation());
            synchronized (conversation) {
                return Optional.of(start(telegramId, conversation));
            }
        }
        if (conversation == null) {
            return Optional.empty();
        }
        synchronized (conversation) {
            return Optional.ofNullable(continueFlow(telegramId, conversation, text, command));
        }
    }

    private String link(String user, String input) {
        try {
            if (!input.matches("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}")) {
                return "Envoyez /lier suivi du code affiché dans E-Bank.";
            }
            credit.link(user, UUID.fromString(input));
            return "Compte associé. Envoyez /credit pour commencer une demande.";
        } catch (RestClientResponseException failure) {
            if (failure.getStatusCode().is4xxClientError()) {
                return "Ce code ne peut pas être utilisé. Vérifiez le statut dans E-Bank ou générez un nouveau code.";
            }
            return "Le service d’association est momentanément indisponible.";
        } catch (RuntimeException failure) {
            return "Le service d’association est momentanément indisponible.";
        }
    }

    private String status(String user, String input) {
        UUID reference = null;
        if (!input.isEmpty()) {
            try {
                reference = UUID.fromString(input);
                if (!reference.toString().equalsIgnoreCase(input)) {
                    return "Envoyez /statut suivi de la référence exacte de votre demande.";
                }
            } catch (IllegalArgumentException failure) {
                return "Envoyez /statut suivi de la référence exacte de votre demande.";
            }
        }
        try {
            if (!credit.linked(user)) {
                return LINK_FIRST;
            }
            var requests = credit.status(user, reference);
            if (requests.isEmpty()) {
                return "Vous n’avez encore aucune demande.";
            }
            return requests.stream().map(request -> request.reference() + " · " + request.status().label)
                    .collect(java.util.stream.Collectors.joining("\n"));
        } catch (RuntimeException failure) {
            return "Aucun statut disponible pour cette demande.";
        }
    }

    private String start(String user, Conversation conversation) {
        conversation.clear();
        try {
            if (!credit.linked(user)) return LINK_FIRST;
        } catch (RuntimeException failure) {
            return "Le service de crédit est momentanément indisponible.";
        }
        conversation.step = Step.AMOUNT;
        conversation.expires = clock.instant().plus(TIME_LIMIT);
        return "Quel montant souhaitez-vous demander en MAD ? Exemple : 12000,50.";
    }

    private String continueFlow(String user, Conversation state, String text, String command) {
        if (state.step == null) return null;
        if (!clock.instant().isBefore(state.expires)) {
            state.clear();
            return "La demande de confirmation a expiré. Envoyez /credit pour recommencer.";
        }
        if (command.equals("annuler") || command.equals("/annuler")) {
            boolean completed = state.step == Step.COMPLETED;
            state.clear();
            return completed ? "La demande a déjà été déposée." : "Demande annulée.";
        }
        return switch (state.step) {
            case AMOUNT -> amount(state, text);
            case DURATION -> duration(state, text);
            case CONFIRM -> confirm(user, state, text);
            case COMPLETED -> text.equalsIgnoreCase(state.confirmation())
                    ? "Demande déjà déposée. Référence " + state.reference : null;
        };
    }

    private String amount(Conversation state, String text) {
        if (!text.matches("[0-9]{1,9}(?:[,.][0-9]{1,2})?")) {
            return "Saisissez un montant positif avec au plus neuf chiffres et deux décimales.";
        }
        var value = new BigDecimal(text.replace(',', '.'));
        if (value.signum() <= 0) return "Le montant doit être supérieur à zéro.";
        state.amount = value;
        state.step = Step.DURATION;
        return "Sur combien de mois, de 1 à 360 ?";
    }

    private String duration(Conversation state, String text) {
        if (!text.matches("[0-9]{1,3}")) return "Saisissez une durée entière, de 1 à 360 mois.";
        int months = Integer.parseInt(text);
        if (months < 1 || months > 360) return "La durée doit être comprise entre 1 et 360 mois.";
        state.duration = months;
        state.code = UUID.randomUUID();
        state.step = Step.CONFIRM;
        state.expires = clock.instant().plus(TIME_LIMIT);
        return "Montant " + state.amount.toPlainString() + " MAD · Durée " + months
                + " mois.\nPour déposer la demande, envoyez " + state.confirmation()
                + " dans les cinq minutes. Vous pouvez envoyer /annuler.";
    }

    private String confirm(String user, Conversation state, String text) {
        if (!text.equalsIgnoreCase(state.confirmation())) {
            return "Pour déposer la demande, envoyez " + state.confirmation() + " ou /annuler.";
        }
        try {
            state.reference = credit.submit(user, state.code, state.amount, state.duration);
            state.step = Step.COMPLETED;
            return "Demande déposée. Référence " + state.reference;
        } catch (RuntimeException failure) {
            return "Le dépôt n’a pas pu être confirmé. Réessayez avec le même code avant son expiration.";
        }
    }

    private enum Step { AMOUNT, DURATION, CONFIRM, COMPLETED }

    private static final class Conversation {
        private Step step;
        private Instant expires;
        private BigDecimal amount;
        private int duration;
        private UUID code;
        private UUID reference;

        private String confirmation() {
            return "CONFIRMER " + code;
        }

        private void clear() {
            step = null;
            expires = null;
            amount = null;
            duration = 0;
            code = null;
            reference = null;
        }
    }
}
