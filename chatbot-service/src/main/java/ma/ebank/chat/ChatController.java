package ma.ebank.chat;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/chat")
class ChatController {
    private final ChatAgent agent;

    ChatController(ChatAgent agent) {
        this.agent = agent;
    }

    @PostMapping
    ChatResponse chat(@AuthenticationPrincipal Jwt principal, @RequestBody @Valid ChatRequest input) {
        UUID conversationId = input.conversationId() == null ? UUID.randomUUID() : input.conversationId();
        ChatReply reply = agent.reply("rest:" + principal.getSubject() + ":" + conversationId, input.message());
        return new ChatResponse(conversationId, reply);
    }

    record ChatRequest(UUID conversationId, @NotBlank @Size(max = 4000) String message) {
    }

    record ChatResponse(UUID conversationId, ChatReply reply) {
    }
}
