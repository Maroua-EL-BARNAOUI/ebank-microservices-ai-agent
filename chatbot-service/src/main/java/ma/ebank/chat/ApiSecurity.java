package ma.ebank.chat;

import ma.ebank.security.JwtAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
class ApiSecurity {
    @Bean
    SecurityFilterChain apiAccess(HttpSecurity http) throws Exception {
        return JwtAccess.configure(http, rules -> rules.requestMatchers("/api/chat").hasRole("CONSEILLER")).build();
    }
}
