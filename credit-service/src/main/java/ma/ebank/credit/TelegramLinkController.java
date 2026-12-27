package ma.ebank.credit;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/credits/telegram-link")
class TelegramLinkController {
    private final TelegramLinks links;

    TelegramLinkController(TelegramLinks links) {
        this.links = links;
    }

    @GetMapping
    LinkStatus status(@AuthenticationPrincipal Jwt principal) {
        return new LinkStatus(links.isLinked(principal.getSubject()));
    }

    @PostMapping
    ResponseEntity<TelegramLinks.LinkCode> issue(@AuthenticationPrincipal Jwt principal) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(links.issue(principal.getSubject()));
    }

    record LinkStatus(boolean linked) {
    }
}
