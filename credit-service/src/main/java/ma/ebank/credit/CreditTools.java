package ma.ebank.credit;

import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.ai.mcp.annotation.McpTool;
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
    public Receipt submit(String telegramId, UUID submissionId, String amount, Integer durationMonths) {
        String client = linkedClient(telegramId);
        if (submissionId == null || amount == null || !amount.matches("[0-9]{1,9}(?:\\.[0-9]{1,2})?")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Paramètres de dépôt invalides.");
        }
        var form = new CreditForm(new BigDecimal(amount), durationMonths);
        var credit = credits.submit(client, form, CreditRequest.Channel.TELEGRAM, submissionId);
        return new Receipt(credit.reference());
    }

    private String linkedClient(String telegramId) {
        return links.clientFor(telegramId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.FORBIDDEN, "Compte Telegram non associé."));
    }

    record Receipt(UUID reference) {
    }
}
