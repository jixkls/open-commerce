package org.opencommerce.storage.integration.s3;

import org.opencommerce.storage.StorageService;
import org.opencommerce.storage.error.ImageStorageException;
import org.opencommerce.storage.helper.StorageKeyValidator;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;

class S3StorageService implements StorageService {

    private static final String IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable";

    private final S3Client s3Client;
    private final String bucket;
    private final String publicBaseUrl;

    S3StorageService(S3Client s3Client, String bucket, String publicBaseUrl) {
        this.s3Client = s3Client;
        this.bucket = bucket;
        this.publicBaseUrl = StorageKeyValidator.normalizeBaseUrl(publicBaseUrl);
    }

    @Override
    public void storePublic(String key, byte[] content, String contentType) {
        String validKey = StorageKeyValidator.validateKey(key);
        try {
            PutObjectRequest request = PutObjectRequest.builder()
                    .bucket(bucket)
                    .key(validKey)
                    .contentType(contentType)
                    .cacheControl(IMMUTABLE_CACHE_CONTROL)
                    .build();
            s3Client.putObject(request, RequestBody.fromBytes(content));
        } catch (SdkException ex) {
            throw new ImageStorageException("Failed to upload object to S3 storage: " + validKey, ex);
        }
    }

    @Override
    public void deletePublic(String key) {
        String validKey = StorageKeyValidator.validateKey(key);
        try {
            DeleteObjectRequest request = DeleteObjectRequest.builder()
                    .bucket(bucket)
                    .key(validKey)
                    .build();
            s3Client.deleteObject(request);
        } catch (SdkException ex) {
            throw new ImageStorageException("Failed to delete object from S3 storage: " + validKey, ex);
        }
    }

    @Override
    public boolean existsPublic(String key) {
        String validKey = StorageKeyValidator.validateKey(key);
        try {
            HeadObjectRequest request = HeadObjectRequest.builder()
                    .bucket(bucket)
                    .key(validKey)
                    .build();
            s3Client.headObject(request);
            return true;
        } catch (NoSuchKeyException ex) {
            return false;
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                return false;
            }
            throw new ImageStorageException("Failed to check object existence in S3 storage: " + validKey, ex);
        } catch (SdkException ex) {
            throw new ImageStorageException("Failed to check object existence in S3 storage: " + validKey, ex);
        }
    }

    @Override
    public String publicUrl(String key) {
        String validKey = StorageKeyValidator.validateKey(key);
        return publicBaseUrl + "/" + validKey;
    }
}
