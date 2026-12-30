package org.opencommerce.storage.integration.s3;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.opencommerce.storage.config.StorageProperties;

class S3StorageConfigTest {

    private final S3StorageConfig config = new S3StorageConfig();

    @Test
    void failsFastWhenRequiredS3PropertiesAreBlank() {
        assertMissing(s3Props("", "us-east-1", "bucket", "ak", "sk", "https://img.example.com"),
                "opencommerce.storage.s3.endpoint");
        assertMissing(s3Props("https://s3.example.com", "us-east-1", "", "ak", "sk", "https://img.example.com"),
                "opencommerce.storage.s3.bucket");
        assertMissing(s3Props("https://s3.example.com", "us-east-1", "bucket", " ", "sk", "https://img.example.com"),
                "opencommerce.storage.s3.access-key");
        assertMissing(s3Props("https://s3.example.com", "us-east-1", "bucket", "ak", "", "https://img.example.com"),
                "opencommerce.storage.s3.secret-key");
        assertMissing(s3Props("https://s3.example.com", "us-east-1", "bucket", "ak", "sk", ""),
                "opencommerce.storage.s3.public-base-url");
    }

    private void assertMissing(StorageProperties properties, String expectedProperty) {
        assertThatThrownBy(() -> config.s3Client(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(expectedProperty);
    }

    private static StorageProperties s3Props(
            String endpoint, String region, String bucket, String accessKey, String secretKey, String publicBaseUrl) {
        return new StorageProperties(
                "s3",
                null,
                new StorageProperties.S3(endpoint, region, bucket, accessKey, secretKey, publicBaseUrl, true),
                null);
    }
}
