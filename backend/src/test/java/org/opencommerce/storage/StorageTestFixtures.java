package org.opencommerce.storage;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import javax.imageio.ImageIO;

public final class StorageTestFixtures {

    private StorageTestFixtures() {
    }

    public static byte[] encodeImage(int width, int height, int type, Color color, String format) throws IOException {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        ImageIO.write(image, format, baos);
        return baos.toByteArray();
    }

    public static byte[] jpegWithFakeExif(int width, int height, String secret) throws IOException {
        byte[] raw = encodeImage(width, height, BufferedImage.TYPE_INT_RGB, Color.GRAY, "jpg");
        byte[] payload = ("Exif\0\0" + secret).getBytes(StandardCharsets.ISO_8859_1);
        int segmentLength = payload.length + 2;

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(raw[0]);
        out.write(raw[1]);
        out.write(0xFF);
        out.write(0xE1);
        out.write((segmentLength >> 8) & 0xFF);
        out.write(segmentLength & 0xFF);
        out.write(payload);
        out.write(raw, 2, raw.length - 2);
        return out.toByteArray();
    }

    public static boolean containsApp1Marker(byte[] bytes) {
        for (int i = 0; i < bytes.length - 1; i++) {
            if ((bytes[i] & 0xFF) == 0xFF && (bytes[i + 1] & 0xFF) == 0xE1) {
                return true;
            }
        }
        return false;
    }
}
