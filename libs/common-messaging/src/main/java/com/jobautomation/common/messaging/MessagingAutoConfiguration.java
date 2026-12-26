package com.jobautomation.common.messaging;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Outbox and idempotent-consumer beans. The consuming application must include
 * {@code com.jobautomation.common.messaging} in {@code @EntityScan} and {@code @EnableJpaRepositories},
 * enable scheduling, and create the two tables in its own Flyway migration.
 */
@AutoConfiguration
@ConditionalOnClass(RabbitTemplate.class)
@EnableConfigurationProperties(OutboxProperties.class)
public class MessagingAutoConfiguration {

  /** Package to add to entity and repository scanning. */
  public static final String PACKAGE = "com.jobautomation.common.messaging";

  @Bean
  OutboxService outboxService(OutboxEventRepository repository, JsonMapper jsonMapper, @Value("${spring.application.name}") String producer) {
    return new OutboxService(repository, jsonMapper, producer);
  }

  @Bean
  OutboxRelay outboxRelay(OutboxEventRepository repository, RabbitTemplate rabbitTemplate, PlatformTransactionManager txManager, OutboxProperties properties) {
    return new OutboxRelay(repository, rabbitTemplate, new TransactionTemplate(txManager), properties);
  }

  @Bean
  IdempotentConsumer idempotentConsumer(ProcessedEventRepository repository) {
    return new IdempotentConsumer(repository);
  }
}
