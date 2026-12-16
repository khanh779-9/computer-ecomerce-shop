package com.techzone.computer;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class TechZoneComputerApplication {

    public static void main(String[] args) {
        SpringApplication.run(TechZoneComputerApplication.class, args);
    }
}
