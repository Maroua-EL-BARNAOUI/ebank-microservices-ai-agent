package ma.ebank.credit;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class CreditTools {
    private final TelegramLinks links;
    private final CreditService credits;

    CreditTools(TelegramLinks links, CreditService credits) {
        this.links = links;
        this.credits = credits;
    }

    @McpTool(name = "credit_submit_telegram", description = "Déposer un crédit confirmé par le bot Telegram.",
            generateOutputSchema = true)
    public Receipt submit(String telegramId, UUID submissionId, String amount, BigDecimal durationMonths) {
        String client = linkedClient(telegramId);
        if (submissionId == null || amount == null || !amount.matches("[0-9]{1,9}(?:\\.[0-9]{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paramètres de dépôt invalides.");
        }
        int months;
        try {
            months = durationMonths == null ? 0 : durationMonths.intValueExact();
        } catch (ArithmeticException invalid) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "La durée doit être un nombre entier de mois.");
        }
        var form = new CreditForm(new BigDecimal(amount), months);
        var credit = credits.submit(client, form, CreditRequest.Channel.TELEGRAM, submissionId);
        return new Receipt(credit.reference());
    }

    @McpTool(name = "credit_status_telegram", description = "Lire le statut des demandes du compte Telegram associé.",
            generateOutputSchema = true)
    public Tracking status(String telegramId,
            @McpToolParam(required = false, description = "Référence exacte de la demande") UUID reference) {
        String client = linkedClient(telegramId);
        var requests = reference == null ? credits.recent(client) : List.of(credits.mine(client, reference));
        return new Tracking(requests.stream().map(request -> new StatusItem(request.reference(), request.status())).toList());
    }

    private String linkedClient(String telegramId) {
        return links.clientFor(telegramId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Compte Telegram non associé."));
    }

    record Tracking(List<StatusItem> requests) {
    }

    record StatusItem(UUID reference, CreditRequest.Status status) {
    }

    record Receipt(UUID reference) {
    }
}
