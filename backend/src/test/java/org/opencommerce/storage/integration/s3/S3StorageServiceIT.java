package org.opencommerce.storage.integration.s3;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.StorageService;
import org.opencommerce.storage.StorageTestFixtures;
import org.opencommerce.storage.dto.ImageVariant;
import org.opencommerce.storage.dto.StoredImage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@Import(TestcontainersConfiguration.class)
class S3StorageServiceIT {

    private static final String BUCKET = "open-commerce-media";

    static final GenericContainer<?> S3_MOCK = new GenericContainer<>(DockerImageName.parse("adobe/s3mock:5.2.3"))
            .withExposedPorts(9090)
            .withEnv("COM_ADOBE_TESTING_S3MOCK_STORE_INITIAL_BUCKETS", BUCKET)
            .waitingFor(Wait.forListeningPort());

    static {
        S3_MOCK.start();
    }

    @DynamicPropertySource
    static void s3Properties(DynamicPropertyRegistry registry) {
        registry.add("opencommerce.storage.type", () -> "s3");
        registry.add("opencommerce.storage.s3.endpoint",
                () -> "http://" + S3_MOCK.getHost() + ":" + S3_MOCK.getMappedPort(9090));
        registry.add("opencommerce.storage.s3.region", () -> "us-east-1");
        registry.add("opencommerce.storage.s3.bucket", () -> BUCKET);
        registry.add("opencommerce.storage.s3.access-key", () -> "test-access-key");
        registry.add("opencommerce.storage.s3.secret-key", () -> "test-secret-key");
        registry.add("opencommerce.storage.s3.public-base-url", () -> "https://img.example.com/");
        registry.add("opencommerce.storage.s3.path-style-access", () -> "true");
    }

    @Autowired
    ApplicationContext applicationContext;

    @Autowired
    ImageUploadService imageUploadService;

    @Autowired
    StorageService storageService;

    @Autowired
    S3Client s3Client;

    @Test
    void storesPublicVariantsInS3WithoutExifAndDeletesAllThree() throws Exception {
        assertThat(storageService).isInstanceOf(S3StorageService.class);
        assertThat(applicationContext.containsBean("localStorageService")).isFalse();
        assertThat(applicationContext.containsBean("localMediaController")).isFalse();

        byte[] raw = StorageTestFixtures.jpegWithFakeExif(400, 300, "S3-EXIF-SECRET");

        StoredImage stored = imageUploadService.upload("products", raw, "sneaker.jpg");

        assertThat(stored.urls().thumb()).isEqualTo("https://img.example.com/" + stored.storageKey() + "_thumb.jpg");
        assertThat(stored.urls().card()).isEqualTo("https://img.example.com/" + stored.storageKey() + "_card.jpg");
        assertThat(stored.urls().zoom()).isEqualTo("https://img.example.com/" + stored.storageKey() + "_zoom.jpg");

        for (ImageVariant variant : ImageVariant.values()) {
            String key = variant.keyFor(stored.storageKey());
            assertThat(storageService.existsPublic(key)).isTrue();

            ResponseBytes<GetObjectResponse> response = s3Client.getObjectAsBytes(
                    GetObjectRequest.builder().bucket(BUCKET).key(key).build());
            assertThat(response.response().contentType()).isEqualTo("image/jpeg");
            assertThat(response.response().cacheControl()).isEqualTo("public, max-age=31536000, immutable");

            byte[] content = response.asByteArray();
            assertThat(StorageTestFixtures.containsApp1Marker(content)).isFalse();
            assertThat(new String(content, StandardCharsets.ISO_8859_1)).doesNotContain("S3-EXIF-SECRET");
        }

        imageUploadService.delete(stored.storageKey());

        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(storageService.existsPublic(variant.keyFor(stored.storageKey()))).isFalse();
        }
    }
}
