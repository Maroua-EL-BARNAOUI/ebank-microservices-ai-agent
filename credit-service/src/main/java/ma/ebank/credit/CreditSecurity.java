package ma.ebank.credit;

import ma.ebank.security.JwtAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class CreditSecurity {
    @Bean
    SecurityFilterChain creditAccess(HttpSecurity http) throws Exception {
        return JwtAccess.configure(http, rules -> rules
                .requestMatchers("/api/credits", "/api/credits/mine/**", "/api/credits/telegram-link").hasRole("CLIENT")
                .requestMatchers("/mcp", "/internal/telegram/**").hasRole("BANK_BOT")
                .requestMatchers("/api/advisor/credits/**").hasRole("CONSEILLER")).build();
    }
}
