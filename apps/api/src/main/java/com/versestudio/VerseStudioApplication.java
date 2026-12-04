package com.versestudio;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class VerseStudioApplication {

    public static void main(String[] args) {
        SpringApplication.run(VerseStudioApplication.class, args);
    }
}
