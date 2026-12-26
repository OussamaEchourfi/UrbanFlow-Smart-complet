package com.urbanflow.trafficdata;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class TrafficDataServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(TrafficDataServiceApplication.class, args);
    }
}
