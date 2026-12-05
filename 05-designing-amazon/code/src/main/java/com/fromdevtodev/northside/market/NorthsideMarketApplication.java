package com.fromdevtodev.northside.market;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class NorthsideMarketApplication {
    public static void main(String[] args) {
        SpringApplication.run(NorthsideMarketApplication.class, args);
    }
}
