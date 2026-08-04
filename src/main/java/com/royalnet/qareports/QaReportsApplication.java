package com.royalnet.qareports;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class QaReportsApplication {
    public static void main(String[] args) {
        SpringApplication.run(QaReportsApplication.class, args);
    }
}
