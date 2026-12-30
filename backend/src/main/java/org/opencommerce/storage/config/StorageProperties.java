package org.opencommerce.storage.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties(prefix = "opencommerce.storage")
public record StorageProperties(
        @DefaultValue("local") String type,
        @DefaultValue Local local,
        @DefaultValue S3 s3,
        @DefaultValue Image image) {

    public StorageProperties {
        if (local == null) {
            local = new Local("./data/media", "/media");
        }
        if (s3 == null) {
            s3 = new S3("", "auto", "", "", "", "", false);
        }
        if (image == null) {
            image = new Image(5_242_880L, 8000, 40_000_000L, 0.85f);
        }
    }

    public record Local(
            @DefaultValue("./data/media") String rootDir,
            @DefaultValue("/media") String publicBaseUrl) {
    }

    public record S3(
            @DefaultValue("") String endpoint,
            @DefaultValue("auto") String region,
            @DefaultValue("") String bucket,
            @DefaultValue("") String accessKey,
            @DefaultValue("") String secretKey,
            @DefaultValue("") String publicBaseUrl,
            @DefaultValue("false") boolean pathStyleAccess) {
    }

    public record Image(
            @DefaultValue("5242880") long maxSizeBytes,
            @DefaultValue("8000") int maxDimension,
            @DefaultValue("40000000") long maxPixels,
            @DefaultValue("0.85") float jpegQuality) {
    }
}
