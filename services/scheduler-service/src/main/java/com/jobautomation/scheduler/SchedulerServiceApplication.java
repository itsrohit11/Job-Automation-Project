package com.jobautomation.scheduler;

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
@EntityScan(basePackages = {"com.jobautomation.scheduler", MessagingAutoConfiguration.PACKAGE})
@EnableJpaRepositories(basePackages = {"com.jobautomation.scheduler", MessagingAutoConfiguration.PACKAGE}, considerNestedRepositories = true)
public class SchedulerServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(SchedulerServiceApplication.class, args);
  }
}
