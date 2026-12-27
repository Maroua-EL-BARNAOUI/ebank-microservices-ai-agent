package ma.ebank.credit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/telegram")
class TelegramInternalController {
    private final TelegramLinks links;

    TelegramInternalController(TelegramLinks links) {
        this.links = links;
    }

    @GetMapping("/{telegramId}")
    TelegramLinkController.LinkStatus linked(@PathVariable String telegramId) {
        return new TelegramLinkController.LinkStatus(links.clientFor(telegramId).isPresent());
    }

    @PostMapping("/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void link(@RequestBody @Valid LinkRequest request) {
        links.redeem(request.telegramId(), request.code());
    }

    record LinkRequest(@NotNull String telegramId, @NotNull UUID code) {
    }
}
