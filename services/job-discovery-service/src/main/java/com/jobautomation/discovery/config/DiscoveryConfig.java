package com.jobautomation.discovery.config;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Configuration(proxyBeanMethods = false)
public class DiscoveryConfig {

  /** Runs are executed one at a time, in the background, so a request never waits for a board to answer. */
  @Bean(destroyMethod = "shutdown")
  ExecutorService discoveryExecutor() {
    return Executors.newSingleThreadExecutor(
        r -> {
          Thread t = new Thread(r, "discovery-run");
          t.setDaemon(true);
          return t;
        });
  }

  @Bean
  TransactionTemplate transactionTemplate(PlatformTransactionManager txManager) {
    return new TransactionTemplate(txManager);
  }
}
