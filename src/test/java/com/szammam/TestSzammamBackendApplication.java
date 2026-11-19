package com.szammam;

import org.springframework.boot.SpringApplication;

public class TestSzammamBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(SzammamBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
