package com.jobautomation.skeleton;

import com.jobautomation.common.security.EnableJwtResourceServer;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@EnableJwtResourceServer
@ConfigurationPropertiesScan
public class SkeletonServiceApplication {

  public static void main(String[] args) {
    SpringApplication.run(SkeletonServiceApplication.class, args);
  }
}
