package ma.ebank.credit;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "ebank.outbox.enabled", matchIfMissing = true)
class CreditKafka {
    @Bean
    NewTopic creditTopic(@Value("${ebank.credit-topic}") String name,
            @Value("${ebank.kafka-replicas:1}") int replicas) {
        return TopicBuilder.name(name).partitions(3).replicas(replicas).build();
    }
}
