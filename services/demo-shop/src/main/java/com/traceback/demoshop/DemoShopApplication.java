package com.traceback.demoshop;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class DemoShopApplication {

  public static void main(String[] args) {
    SpringApplication.run(DemoShopApplication.class, args);
  }
}
