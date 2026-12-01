package com.fromdevtodev.northside;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Northside Clinic booking: a modular monolith with one relational database.
 * All booking code lives in the {@code booking} package.
 */
@SpringBootApplication
public class NorthsideApplication {

    public static void main(String[] args) {
        SpringApplication.run(NorthsideApplication.class, args);
    }
}
