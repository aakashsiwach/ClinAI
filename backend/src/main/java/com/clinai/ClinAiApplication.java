package com.clinai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ClinAiApplication {
    public static void main(String[] args) {
        SpringApplication.run(ClinAiApplication.class, args);
    }
}
