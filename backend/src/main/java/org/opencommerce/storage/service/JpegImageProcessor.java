package org.opencommerce.storage.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.opencommerce.storage.config.StorageProperties;
import org.opencommerce.storage.dto.ImageVariant;
import org.opencommerce.storage.error.InvalidImageException;
import org.springframework.stereotype.Component;

@Component
class JpegImageProcessor implements ImageProcessor {

    private static final String JPEG_CONTENT_TYPE = "image/jpeg";

    private final StorageProperties.Image imageProps;

    JpegImageProcessor(StorageProperties properties) {
        this.imageProps = properties.image();
    }

    @Override
    public List<ProcessedAsset> process(byte[] rawBytes, String originalFilename) {
        if (rawBytes == null || rawBytes.length == 0) {
            throw new InvalidImageException("Image file must not be empty");
        }
        if (rawBytes.length > imageProps.maxSizeBytes()) {
            throw new InvalidImageException(
                    "Image file exceeds maximum allowed size of " + imageProps.maxSizeBytes() + " bytes");
        }

        DetectedFormat format = detectFormat(rawBytes);
        validateExtension(originalFilename, format);

        BufferedImage source = decodeValidated(rawBytes, format);
        List<ProcessedAsset> assets = new ArrayList<>(ImageVariant.values().length);
        for (ImageVariant variant : ImageVariant.values()) {
            BufferedImage resized = renderOnWhiteCanvas(source, variant.maxSide());
            assets.add(new ProcessedAsset(
                    variant.keySuffix(), encodeJpeg(resized, imageProps.jpegQuality()), JPEG_CONTENT_TYPE));
        }
        return assets;
    }

    private BufferedImage decodeValidated(byte[] rawBytes, DetectedFormat format) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
            if (input == null) {
                throw new InvalidImageException("Unable to read image stream");
            }
            ImageReader reader = findReader(format);
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                validateDimensions(width, height);

                BufferedImage decoded = reader.read(0);
                if (decoded == null) {
                    throw new InvalidImageException("Image could not be decoded");
                }
                return decoded;
            } finally {
                reader.dispose();
            }
        } catch (InvalidImageException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new InvalidImageException("Corrupt or unreadable image file");
        }
    }

    private void validateDimensions(int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new InvalidImageException("Image dimensions must be positive");
        }
        if (width > imageProps.maxDimension() || height > imageProps.maxDimension()) {
            throw new InvalidImageException(
                    "Image dimensions exceed maximum of " + imageProps.maxDimension() + "px per side");
        }
        long pixels = (long) width * height;
        if (pixels > imageProps.maxPixels()) {
            throw new InvalidImageException(
                    "Image pixel count exceeds maximum of " + imageProps.maxPixels() + " pixels");
        }
    }

    private static ImageReader findReader(DetectedFormat format) {
        Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName(format.readerFormat);
        if (!readers.hasNext()) {
            throw new InvalidImageException("No image decoder available for format: " + format.readerFormat);
        }
        return readers.next();
    }

    private static BufferedImage renderOnWhiteCanvas(BufferedImage source, int maxSide) {
        int srcWidth = source.getWidth();
        int srcHeight = source.getHeight();
        int longestSide = Math.max(srcWidth, srcHeight);
        double scale = Math.min(1.0, (double) maxSide / longestSide);
        int targetWidth = Math.max(1, (int) Math.round(srcWidth * scale));
        int targetHeight = Math.max(1, (int) Math.round(srcHeight * scale));

        BufferedImage canvas = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = canvas.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, targetWidth, targetHeight);
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            graphics.dispose();
        }
        return canvas;
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new IllegalStateException("No JPEG image writer available");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(baos)) {
            writer.setOutput(output);
            ImageWriteParam params = writer.getDefaultWriteParam();
            params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            params.setCompressionQuality(quality);
            // Passing null metadata drops all EXIF/XMP/IPTC segments and re-encoding removes trailing payloads.
            writer.write(null, new IIOImage(image, null, null), params);
            output.flush();
            return baos.toByteArray();
        } catch (IOException ex) {
            throw new InvalidImageException("Failed to re-encode image as JPEG");
        } finally {
            writer.dispose();
        }
    }

    private static DetectedFormat detectFormat(byte[] bytes) {
        if (bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xD8
                && (bytes[2] & 0xFF) == 0xFF) {
            return DetectedFormat.JPEG;
        }
        if (bytes.length >= 8
                && (bytes[0] & 0xFF) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4E
                && bytes[3] == 0x47
                && bytes[4] == 0x0D
                && bytes[5] == 0x0A
                && bytes[6] == 0x1A
                && bytes[7] == 0x0A) {
            return DetectedFormat.PNG;
        }
        if (bytes.length >= 12
                && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return DetectedFormat.WEBP;
        }
        throw new InvalidImageException("Unsupported image format; only JPEG, PNG, and WebP are allowed");
    }

    private static void validateExtension(String originalFilename, DetectedFormat format) {
        if (originalFilename == null || originalFilename.isBlank()) {
            return;
        }
        int lastDot = originalFilename.lastIndexOf('.');
        if (lastDot < 0 || lastDot == originalFilename.length() - 1) {
            return;
        }
        String extension = originalFilename.substring(lastDot + 1).toLowerCase(Locale.ROOT);
        if (!format.allowedExtensions.contains(extension)) {
            throw new InvalidImageException(
                    "File extension '." + extension + "' does not match detected format " + format.readerFormat);
        }
    }

    private enum DetectedFormat {
        JPEG("JPEG", Set.of("jpg", "jpeg")),
        PNG("PNG", Set.of("png")),
        WEBP("WEBP", Set.of("webp"));

        final String readerFormat;
        final Set<String> allowedExtensions;

        DetectedFormat(String readerFormat, Set<String> allowedExtensions) {
            this.readerFormat = readerFormat;
            this.allowedExtensions = allowedExtensions;
        }
    }
}
