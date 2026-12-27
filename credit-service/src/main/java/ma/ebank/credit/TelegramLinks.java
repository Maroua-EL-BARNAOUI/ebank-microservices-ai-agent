package ma.ebank.credit;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class TelegramLinks {
    private final JdbcClient db;

    TelegramLinks(JdbcClient db) {
        this.db = db;
    }

    boolean isLinked(String client) {
        return db.sql("SELECT EXISTS(SELECT 1 FROM telegram_link WHERE client_id = :client AND telegram_id IS NOT NULL)")
                .param("client", client).query(Boolean.class).single();
    }

    LinkCode issue(String client) {
        String code = UUID.randomUUID().toString();
        var expires = OffsetDateTime.now(ZoneOffset.UTC).plusMinutes(10);
        int changed = db.sql("""
                INSERT INTO telegram_link (client_id, code_digest, expires_at) VALUES (:client, :digest, :expires)
                ON CONFLICT (client_id) DO UPDATE
                    SET code_digest = EXCLUDED.code_digest, expires_at = EXCLUDED.expires_at
                    WHERE telegram_link.telegram_id IS NULL
                """).param("client", client).param("digest", digest(code)).param("expires", expires).update();
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce compte est déjà associé à Telegram.");
        }
        return new LinkCode(code, expires);
    }

    private static String digest(String code) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 indisponible", exception);
        }
    }

    record LinkCode(String code, OffsetDateTime expiresAt) {
    }
}
