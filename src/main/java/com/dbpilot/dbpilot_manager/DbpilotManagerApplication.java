package com.dbpilot.dbpilot_manager;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling

@SpringBootApplication
public class DbpilotManagerApplication {

	public static void main(String[] args) {
		SpringApplication.run(DbpilotManagerApplication.class, args);
	}

}
