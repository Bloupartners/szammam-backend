package com.szammam;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class SzammamBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(SzammamBackendApplication.class, args);
	}

}
