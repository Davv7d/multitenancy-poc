package com.example.tenancy;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TenancyPocApplication {

    public static void main(String[] args) {
        SpringApplication.run(TenancyPocApplication.class, args);
    }
}
