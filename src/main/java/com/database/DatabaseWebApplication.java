package com.database;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

@SpringBootApplication
@EnableAspectJAutoProxy
public class DatabaseWebApplication {
    public static void main(String[] args) {
        SpringApplication.run(DatabaseWebApplication.class, args);
    }
}