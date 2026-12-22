package org.opencommerce.storage.integration.local;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.opencommerce.TestcontainersConfiguration;
import org.opencommerce.storage.ImageUploadService;
import org.opencommerce.storage.StorageTestFixtures;
import org.opencommerce.storage.dto.StoredImage;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest(webEnvironment = WebEnvironment.MOCK)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class LocalMediaControllerIT {

    @TempDir
    static Path mediaRootDir;

    @DynamicPropertySource
    static void storageProperties(DynamicPropertyRegistry registry) {
        registry.add("opencommerce.storage.type", () -> "local");
        registry.add("opencommerce.storage.local.root-dir", () -> mediaRootDir.toString());
        registry.add("opencommerce.storage.local.public-base-url", () -> "/media");
    }

    @Autowired
    ImageUploadService imageUploadService;

    @Autowired
    MockMvcTester mockMvc;

    @Test
    void servesUploadedVariantWithImmutableCacheHeadersAndNoExif() throws Exception {
        byte[] raw = StorageTestFixtures.jpegWithFakeExif(300, 200, "LOCAL-EXIF-SECRET");

        StoredImage stored = imageUploadService.upload("products", raw, "photo.jpg");

        var result = mockMvc.get().uri(stored.urls().thumb()).exchange();
        assertThat(result).hasStatusOk();
        assertThat(result).hasHeader("Content-Type", "image/jpeg");
        assertThat(result).hasHeader("Cache-Control", "public, max-age=31536000, immutable");
        assertThat(result).hasHeader("X-Content-Type-Options", "nosniff");

        byte[] servedBytes = result.getResponse().getContentAsByteArray();
        assertThat(StorageTestFixtures.containsApp1Marker(servedBytes)).isFalse();
        assertThat(new String(servedBytes, StandardCharsets.ISO_8859_1)).doesNotContain("LOCAL-EXIF-SECRET");

        imageUploadService.delete(stored.storageKey());
        assertThat(mockMvc.get().uri(stored.urls().thumb())).hasStatus(404);
    }

    @Test
    void returnsNotFoundForMissingFile() {
        assertThat(mockMvc.get().uri("/media/products/does-not-exist_thumb.jpg"))
                .hasStatus(404);
    }

    @Test
    void rejectsTraversalKeys() {
        assertThat(mockMvc.get().uri("/media/products/../secret.jpg"))
                .hasStatus4xxClientError();
        assertThat(mockMvc.get().uri("/media/products/%2e%2e/secret.jpg"))
                .hasStatus4xxClientError();
        assertThat(mockMvc.get().uri("/media/products//double.jpg"))
                .hasStatus4xxClientError();
    }
}
