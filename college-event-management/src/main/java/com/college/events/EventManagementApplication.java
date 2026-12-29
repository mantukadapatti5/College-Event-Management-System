package com.college.events;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Starting point of the project. Run this class to start the server.
 * @EnableScheduling lets the reminder job (ReminderScheduler) run automatically every hour.
 */
@SpringBootApplication
@EnableScheduling
public class EventManagementApplication {

    public static void main(String[] args) {
        SpringApplication.run(EventManagementApplication.class, args);
        System.out.println("\n=== College Event Management System started ===");
        System.out.println("Open http://localhost:8080 in your browser\n");
    }
}
