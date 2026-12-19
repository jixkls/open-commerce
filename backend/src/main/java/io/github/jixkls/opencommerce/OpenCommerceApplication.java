package io.github.jixkls.opencommerce;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@ConfigurationPropertiesScan
public class OpenCommerceApplication {

    public static void main(String[] args) {
        SpringApplication.run(OpenCommerceApplication.class, args);
    }
}
