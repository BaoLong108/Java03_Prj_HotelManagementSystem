package com.hotelpms;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class HotelPmsApiApplication {

	@org.springframework.context.annotation.Bean
	java.time.Clock clock() {
		return java.time.Clock.systemUTC();
	}

	public static void main(String[] args) {
		SpringApplication.run(HotelPmsApiApplication.class, args);
	}

}
