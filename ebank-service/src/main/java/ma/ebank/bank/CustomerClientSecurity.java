package ma.ebank.bank;

import feign.RequestInterceptor;
import ma.ebank.security.MachineToken;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class CustomerClientSecurity {
    @Bean
    MachineToken customerLookupToken(
            @Value("${spring.security.oauth2.resourceserver.jwt.issuer-uri}") String issuer,
            @Value("${BANK_CLIENT_SECRET:}") String secret) {
        return new MachineToken(issuer, "ebank-bank", secret);
    }

    @Bean
    RequestInterceptor customerLookupAuthorization(MachineToken token) {
        return request -> request.header("Authorization", "Bearer " + token.value());
    }
}
