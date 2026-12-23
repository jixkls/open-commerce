package org.opencommerce.storage.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.opencommerce.storage.StorageTestFixtures.containsApp1Marker;
import static org.opencommerce.storage.StorageTestFixtures.encodeImage;
import static org.opencommerce.storage.StorageTestFixtures.jpegWithFakeExif;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.opencommerce.storage.ObjectStorage;
import org.opencommerce.storage.config.StorageProperties;
import org.opencommerce.storage.dto.ImageVariant;
import org.opencommerce.storage.dto.StoredImage;
import org.opencommerce.storage.error.InvalidImageException;
import org.opencommerce.storage.error.StorageException;

class ImageUploadServiceTest {

    // 320x200 lossless solid-blue WebP generated with ImageMagick.
    private static final byte[] VALID_WEBP_320X200 = Base64.getDecoder()
            .decode("UklGRiQAAABXRUJQVlA4TBgAAAAvP8ExAAdQvFKUu/8BAEX6/58i+p/6/2c=");

    private static final String EXIF_SECRET = "GPS-SECRET-COORD";

    private InMemoryObjectStorage storage;
    private DefaultImageUploadService service;

    @BeforeEach
    void setUp() {
        StorageProperties props = new StorageProperties(
                "local",
                new StorageProperties.Local("./data/media", "/media"),
                null,
                new StorageProperties.Image(5_242_880L, 8000, 40_000_000L, 0.85f));
        storage = new InMemoryObjectStorage("/media");
        service = new DefaultImageUploadService(new JpegImageProcessor(props), new MediaAssetUploader(storage), storage);
    }

    @Test
    void resizesLargeJpegIntoAllThreeVariantsPreservingAspectRatio() throws Exception {
        byte[] raw = encodeImage(2000, 1000, BufferedImage.TYPE_INT_RGB, Color.RED, "jpg");

        StoredImage stored = service.upload("products", raw, "shirt.jpg");

        assertThat(stored.storageKey()).startsWith("products/");
        assertThat(stored.urls().thumb()).isEqualTo("/media/" + stored.storageKey() + "_thumb.jpg");
        assertThat(stored.urls().card()).isEqualTo("/media/" + stored.storageKey() + "_card.jpg");
        assertThat(stored.urls().zoom()).isEqualTo("/media/" + stored.storageKey() + "_zoom.jpg");

        BufferedImage thumb = readImage(storage.get(ImageVariant.THUMB.keyFor(stored.storageKey())));
        BufferedImage card = readImage(storage.get(ImageVariant.CARD.keyFor(stored.storageKey())));
        BufferedImage zoom = readImage(storage.get(ImageVariant.ZOOM.keyFor(stored.storageKey())));

        assertThat(thumb.getWidth()).isEqualTo(200);
        assertThat(thumb.getHeight()).isEqualTo(100);
        assertThat(card.getWidth()).isEqualTo(600);
        assertThat(card.getHeight()).isEqualTo(300);
        assertThat(zoom.getWidth()).isEqualTo(1600);
        assertThat(zoom.getHeight()).isEqualTo(800);
    }

    @Test
    void flattensTransparentPngOntoWhiteWithoutUpscaling() throws Exception {
        BufferedImage png = new BufferedImage(120, 80, BufferedImage.TYPE_INT_ARGB);
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(png, "png", baos);

        StoredImage stored = service.upload("banners", baos.toByteArray(), "logo.png");

        for (ImageVariant variant : ImageVariant.values()) {
            BufferedImage result = readImage(storage.get(variant.keyFor(stored.storageKey())));
            assertThat(result.getWidth()).isEqualTo(120);
            assertThat(result.getHeight()).isEqualTo(80);
            Color pixel = new Color(result.getRGB(10, 10));
            assertThat(pixel.getRed()).isGreaterThan(250);
            assertThat(pixel.getGreen()).isGreaterThan(250);
            assertThat(pixel.getBlue()).isGreaterThan(250);
        }
    }

    @Test
    void decodesWebpAndStoresAllThreeJpegVariantsWithoutUpscaling() throws Exception {
        StoredImage stored = service.upload("blog", VALID_WEBP_320X200, "cover.webp");

        BufferedImage thumb = readImage(storage.get(ImageVariant.THUMB.keyFor(stored.storageKey())));
        BufferedImage card = readImage(storage.get(ImageVariant.CARD.keyFor(stored.storageKey())));
        BufferedImage zoom = readImage(storage.get(ImageVariant.ZOOM.keyFor(stored.storageKey())));

        assertThat(thumb.getWidth()).isEqualTo(200);
        assertThat(thumb.getHeight()).isEqualTo(125);
        assertThat(card.getWidth()).isEqualTo(320);
        assertThat(card.getHeight()).isEqualTo(200);
        assertThat(zoom.getWidth()).isEqualTo(320);
        assertThat(zoom.getHeight()).isEqualTo(200);
    }

    @Test
    void stripsExifApp1SegmentFromJpeg() throws Exception {
        byte[] jpegWithExif = jpegWithFakeExif(300, 200, EXIF_SECRET);
        assertThat(containsApp1Marker(jpegWithExif)).isTrue();

        StoredImage stored = service.upload("products", jpegWithExif, "camera.jpeg");

        for (ImageVariant variant : ImageVariant.values()) {
            byte[] storedBytes = storage.get(variant.keyFor(stored.storageKey()));
            assertThat(containsApp1Marker(storedBytes)).isFalse();
            assertThat(new String(storedBytes, StandardCharsets.ISO_8859_1)).doesNotContain(EXIF_SECRET);
        }
    }

    @Test
    void stripsTrailingPolyglotPayloadAfterJpegEoi() throws Exception {
        byte[] base = encodeImage(100, 100, BufferedImage.TYPE_INT_RGB, Color.BLUE, "jpg");
        byte[] payload = "<script>alert(1)</script>".getBytes(StandardCharsets.UTF_8);
        byte[] polyglot = new byte[base.length + payload.length];
        System.arraycopy(base, 0, polyglot, 0, base.length);
        System.arraycopy(payload, 0, polyglot, base.length, payload.length);

        StoredImage stored = service.upload("products", polyglot, "polyglot.jpg");

        for (ImageVariant variant : ImageVariant.values()) {
            byte[] storedBytes = storage.get(variant.keyFor(stored.storageKey()));
            assertThat(new String(storedBytes, StandardCharsets.UTF_8)).doesNotContain("<script>");
        }
    }

    @Test
    void rejectsHtmlRenamedAsJpg() {
        byte[] html = "<html><body>not an image</body></html>".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> service.upload("products", html, "evil.jpg"))
                .isInstanceOf(InvalidImageException.class);
    }

    @Test
    void rejectsMismatchedExtension() throws Exception {
        byte[] png = encodeImage(50, 50, BufferedImage.TYPE_INT_ARGB, Color.GREEN, "png");

        assertThatThrownBy(() -> service.upload("products", png, "fake.jpg"))
                .isInstanceOf(InvalidImageException.class)
                .hasMessageContaining(".jpg");
    }

    @Test
    void rejectsEmptyAndOversizedFiles() {
        assertThatThrownBy(() -> service.upload("products", new byte[0], "empty.jpg"))
                .isInstanceOf(InvalidImageException.class);

        byte[] oversized = new byte[5_242_881];
        oversized[0] = (byte) 0xFF;
        oversized[1] = (byte) 0xD8;
        oversized[2] = (byte) 0xFF;
        assertThatThrownBy(() -> service.upload("products", oversized, "big.jpg"))
                .isInstanceOf(InvalidImageException.class)
                .hasMessageContaining("maximum allowed size");
    }

    @Test
    void rejectsImagesExceedingDimensionOrPixelLimits() throws Exception {
        StorageProperties strictProps = new StorageProperties(
                "local",
                new StorageProperties.Local("./data/media", "/media"),
                null,
                new StorageProperties.Image(5_242_880L, 100, 5000L, 0.85f));
        DefaultImageUploadService strictService =
                new DefaultImageUploadService(new JpegImageProcessor(strictProps), new MediaAssetUploader(storage), storage);

        byte[] tooWide = encodeImage(120, 40, BufferedImage.TYPE_INT_RGB, Color.BLACK, "png");
        assertThatThrownBy(() -> strictService.upload("products", tooWide, "wide.png"))
                .isInstanceOf(InvalidImageException.class)
                .hasMessageContaining("dimensions");

        byte[] tooManyPixels = encodeImage(80, 80, BufferedImage.TYPE_INT_RGB, Color.BLACK, "png");
        assertThatThrownBy(() -> strictService.upload("products", tooManyPixels, "dense.png"))
                .isInstanceOf(InvalidImageException.class)
                .hasMessageContaining("pixel count");
    }

    @Test
    void rejectsInvalidFolders() throws Exception {
        byte[] valid = encodeImage(40, 40, BufferedImage.TYPE_INT_RGB, Color.CYAN, "jpg");

        assertThatThrownBy(() -> service.upload("../escape", valid, "a.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload("products/../evil", valid, "a.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload("/products", valid, "a.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.upload("products/", valid, "a.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deletesAllThreeVariants() throws Exception {
        byte[] valid = encodeImage(80, 80, BufferedImage.TYPE_INT_RGB, Color.ORANGE, "jpg");
        StoredImage stored = service.upload("products", valid, "item.jpg");

        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(storage.existsPublic(variant.keyFor(stored.storageKey()))).isTrue();
        }

        service.delete(stored.storageKey());

        for (ImageVariant variant : ImageVariant.values()) {
            assertThat(storage.existsPublic(variant.keyFor(stored.storageKey()))).isFalse();
        }
    }

    @Test
    void rollsBackStoredVariantsWhenLaterVariantFails() throws Exception {
        InMemoryObjectStorage failingStorage = new InMemoryObjectStorage("/media", 2);
        StorageProperties props = new StorageProperties(
                "local",
                new StorageProperties.Local("./data/media", "/media"),
                null,
                new StorageProperties.Image(5_242_880L, 8000, 40_000_000L, 0.85f));
        DefaultImageUploadService failingService = new DefaultImageUploadService(
                new JpegImageProcessor(props), new MediaAssetUploader(failingStorage), failingStorage);
        byte[] valid = encodeImage(80, 80, BufferedImage.TYPE_INT_RGB, Color.MAGENTA, "jpg");

        assertThatThrownBy(() -> failingService.upload("products", valid, "item.jpg"))
                .isInstanceOf(StorageException.class);
        assertThat(failingStorage.objects).isEmpty();
    }

    private static BufferedImage readImage(byte[] bytes) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(bytes));
    }

    private static final class InMemoryObjectStorage implements ObjectStorage {

        private final String baseUrl;
        private final int failOnPutNumber;
        private final Map<String, byte[]> objects = new HashMap<>();
        private int puts;

        InMemoryObjectStorage(String baseUrl) {
            this(baseUrl, Integer.MAX_VALUE);
        }

        InMemoryObjectStorage(String baseUrl, int failOnPutNumber) {
            this.baseUrl = baseUrl;
            this.failOnPutNumber = failOnPutNumber;
        }

        @Override
        public void storePublic(String key, byte[] content, String contentType) {
            puts++;
            if (puts == failOnPutNumber) {
                throw new StorageException("Simulated storage failure");
            }
            objects.put(key, content);
        }

        @Override
        public void deletePublic(String key) {
            objects.remove(key);
        }

        @Override
        public boolean existsPublic(String key) {
            return objects.containsKey(key);
        }

        @Override
        public String publicUrl(String key) {
            return baseUrl + "/" + key;
        }

        byte[] get(String key) {
            return objects.get(key);
        }
    }
}
