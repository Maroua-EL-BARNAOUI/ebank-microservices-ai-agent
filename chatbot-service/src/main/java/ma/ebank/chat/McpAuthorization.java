package ma.ebank.chat;

import io.modelcontextprotocol.client.transport.customizer.McpAsyncHttpClientRequestCustomizer;
import ma.ebank.security.MachineToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

@Configuration(proxyBeanMethods = false)
class McpAuthorization {
    @Bean
    MachineToken chatbotToken(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${CHATBOT_CLIENT_SECRET:}") String secret) {
        return new MachineToken(issuer, "ebank-chatbot", secret);
    }

    @Bean
    McpAsyncHttpClientRequestCustomizer authorizeMcp(MachineToken token) {
        return (request, method, uri, body, context) -> Mono.fromCallable(
                () -> request.setHeader("Authorization", "Bearer " + token.value()))
                .subscribeOn(Schedulers.boundedElastic());
    }
}
