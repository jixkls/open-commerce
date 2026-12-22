package org.opencommerce.storage.integration.s3;

import java.net.URI;
import org.opencommerce.storage.StorageService;
import org.opencommerce.storage.config.StorageProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "opencommerce.storage", name = "type", havingValue = "s3")
class S3StorageConfig {

    @Bean(destroyMethod = "close")
    S3Client s3Client(StorageProperties properties) {
        StorageProperties.S3 s3 = properties.s3();
        requireNonBlank(s3.endpoint(), "opencommerce.storage.s3.endpoint");
        requireNonBlank(s3.region(), "opencommerce.storage.s3.region");
        requireNonBlank(s3.bucket(), "opencommerce.storage.s3.bucket");
        requireNonBlank(s3.accessKey(), "opencommerce.storage.s3.access-key");
        requireNonBlank(s3.secretKey(), "opencommerce.storage.s3.secret-key");
        requireNonBlank(s3.publicBaseUrl(), "opencommerce.storage.s3.public-base-url");

        return S3Client.builder()
                .endpointOverride(URI.create(s3.endpoint()))
                .region(Region.of(s3.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(s3.accessKey(), s3.secretKey())))
                .serviceConfiguration(S3Configuration.builder()
                        .pathStyleAccessEnabled(s3.pathStyleAccess())
                        .build())
                .build();
    }

    @Bean
    StorageService s3StorageService(S3Client s3Client, StorageProperties properties) {
        StorageProperties.S3 s3 = properties.s3();
        return new S3StorageService(s3Client, s3.bucket(), s3.publicBaseUrl());
    }

    private static void requireNonBlank(String value, String propertyName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Missing required property: " + propertyName);
        }
    }
}
