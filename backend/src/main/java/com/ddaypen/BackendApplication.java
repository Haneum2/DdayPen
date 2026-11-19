package com.ddaypen;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class BackendApplication {

	public static void main(String[] args) {
		com.ddaypen.web.DatabaseUrl.applyFrom(System.getenv()); // 배포: DATABASE_URL(postgres://…) → JDBC
		SpringApplication.run(BackendApplication.class, args);
	}

}
