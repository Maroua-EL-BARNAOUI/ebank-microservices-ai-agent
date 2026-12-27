package ma.ebank.notification;

import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class NotificationController {
    private final NotificationInbox inbox;

    NotificationController(NotificationInbox inbox) {
        this.inbox = inbox;
    }

    @GetMapping("/api/notifications")
    List<NotificationInbox.Notification> own(@AuthenticationPrincipal Jwt principal) {
        return inbox.forClient(principal.getSubject());
    }
}
