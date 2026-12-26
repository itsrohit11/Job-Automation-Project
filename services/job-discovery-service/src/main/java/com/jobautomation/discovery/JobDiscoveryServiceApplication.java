package com.jobautomation.discovery;

import com.jobautomation.common.messaging.MessagingAutoConfiguration;
import com.jobautomation.common.security.EnableJwtResourceServer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableJwtResourceServer
@ConfigurationPropertiesScan
@EnableScheduling
// This service's own tables plus the shared outbox / processed-event tables of common-messaging.
@EntityScan(basePackages = {"com.jobautomation.discovery", MessagingAutoConfiguration.PACKAGE})
@EnableJpaRepositories(basePackages = {"com.jobautomation.discovery", MessagingAutoConfiguration.PACKAGE}, considerNestedRepositories = true)
public class JobDiscoveryServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(JobDiscoveryServiceApplication.class, args);
  }
}
