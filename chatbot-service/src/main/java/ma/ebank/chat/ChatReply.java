package ma.ebank.chat;

import java.util.UUID;

public record ChatReply(Status status, String message, UUID confirmationCode) {
    static ChatReply of(Status status, String message) {
        return new ChatReply(status, message, null);
    }

    public enum Status {
        ANSWER,
        CONFIRMATION_REQUIRED,
        EXECUTED,
        CANCELLED,
        INVALID_CONFIRMATION,
        ERROR
    }
}
