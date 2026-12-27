package ma.ebank.credit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class CreditController {
    private final CreditService credits;

    CreditController(CreditService credits) {
        this.credits = credits;
    }

    @PostMapping("/api/credits")
    ResponseEntity<CreditRequest> submit(@AuthenticationPrincipal Jwt principal, @RequestBody @Valid CreditForm form) {
        var request = credits.submit(principal.getSubject(), form, CreditRequest.Channel.ANGULAR, null);
        return ResponseEntity.created(URI.create("/api/credits/mine/" + request.reference())).body(request);
    }

    @GetMapping("/api/credits/mine")
    List<CreditRequest> mine(@AuthenticationPrincipal Jwt principal) {
        return credits.mine(principal.getSubject());
    }

    @GetMapping("/api/credits/mine/{reference}")
    CreditRequest mine(@AuthenticationPrincipal Jwt principal, @PathVariable UUID reference) {
        return credits.mine(principal.getSubject(), reference);
    }

    @GetMapping("/api/advisor/credits")
    List<CreditRequest> list() {
        return credits.list();
    }

    @PostMapping("/api/advisor/credits/{reference}/decision")
    CreditRequest decide(@PathVariable UUID reference, @RequestBody @Valid DecisionForm form) {
        return credits.decide(reference, form.decision(), form.reason());
    }

    @GetMapping("/api/advisor/credits/dashboard")
    CreditService.Dashboard dashboard(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return credits.dashboard(from, to);
    }

    record DecisionForm(@NotNull CreditService.Decision decision, @NotBlank @Size(max = 500) String reason) {
    }
}
