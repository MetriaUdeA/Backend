package com.udea.metria;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class MetriaApplication {

	public static void main(String[] args) {
		SpringApplication.run(MetriaApplication.class, args);
	}

}
