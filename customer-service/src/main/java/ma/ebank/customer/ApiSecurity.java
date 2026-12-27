package ma.ebank.customer;

import ma.ebank.security.JwtAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ApiSecurity {
    @Bean
    SecurityFilterChain apiAccess(HttpSecurity http) throws Exception {
        return JwtAccess.configure(http, rules -> rules.requestMatchers("/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/mcp").hasAnyRole("CONSEILLER", "BANK_BOT")
                        .requestMatchers(HttpMethod.GET, "/api/customers/{id}").hasAnyRole("CONSEILLER", "BANK_LOOKUP")
                        .requestMatchers("/api/customers/**").hasRole("CONSEILLER")).build();
    }
}
