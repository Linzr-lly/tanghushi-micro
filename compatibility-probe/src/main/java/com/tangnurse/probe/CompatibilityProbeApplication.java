package com.tangnurse.probe;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;

@SpringBootApplication
@EnableFeignClients
public class CompatibilityProbeApplication {

    public static void main(String[] args) {
        SpringApplication.run(CompatibilityProbeApplication.class, args);
    }
}
