package com.jobautomation.userprofile;

import com.jobautomation.common.security.EnableJwtResourceServer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication
@EnableJwtResourceServer
@ConfigurationPropertiesScan
// The profile repositories are grouped as nested interfaces in Repositories; Spring Data ignores nested ones by default.
@EnableJpaRepositories(considerNestedRepositories = true)
public class UserProfileServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(UserProfileServiceApplication.class, args);
  }
}
