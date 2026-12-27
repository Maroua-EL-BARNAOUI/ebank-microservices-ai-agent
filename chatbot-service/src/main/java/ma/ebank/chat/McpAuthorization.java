package ma.ebank.chat;

import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import ma.ebank.security.MachineToken;
import org.springframework.ai.mcp.customizer.McpClientCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class McpAuthorization {
    @Bean
    MachineToken chatbotToken(@Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${CHATBOT_CLIENT_SECRET:}") String secret) {
        return new MachineToken(issuer, "ebank-chatbot", secret);
    }

    @Bean
    McpClientCustomizer<HttpClientStreamableHttpTransport.Builder> authorizeMcp(MachineToken token) {
        return (name, transport) -> transport.addHttpRequestCustomizer(
                (request, method, uri, body, context) -> request.setHeader("Authorization", "Bearer " + token.value()));
    }
}
