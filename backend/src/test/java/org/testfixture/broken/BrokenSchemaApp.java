package org.testfixture.broken;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;

@SpringBootApplication
@EntityScan(basePackageClasses = BrokenEntity.class)
public class BrokenSchemaApp {
}
