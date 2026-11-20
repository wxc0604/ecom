package com.ecom.ai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class EcomAiApplication {

    public static void main(String[] args) {
        SpringApplication.run(EcomAiApplication.class, args);
    }
}
