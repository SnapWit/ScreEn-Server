package com.snapwit.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SnapwitServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(SnapwitServerApplication.class, args);
    }
}
