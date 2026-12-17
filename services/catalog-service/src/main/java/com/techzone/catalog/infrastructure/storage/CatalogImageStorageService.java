package com.techzone.catalog.infrastructure.storage;

import com.techzone.catalog.domain.exception.ImageStorageException;
import com.techzone.catalog.domain.model.UploadedCatalogImage;
import com.techzone.catalog.domain.repository.CatalogImageStorage;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.SetBucketPolicyArgs;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.util.Locale;
import java.util.UUID;

@Component
public class CatalogImageStorageService implements CatalogImageStorage {

    private static final long MAX_FILE_SIZE = 10 * 1024 * 1024L;

    private final MinioClient minioClient;
    private final String endpoint;
    private final String bucket;

    public CatalogImageStorageService(
            MinioClient minioClient,
            @Value("${MINIO_ENDPOINT:http://localhost:9000}") String endpoint,
            @Value("${MINIO_BUCKET:computer-shop-storage}") String bucket
    ) {
        this.minioClient = minioClient;
        this.endpoint = endpoint.replaceAll("/$", "");
        this.bucket = bucket;
    }

    @Override
    public UploadedCatalogImage upload(
            String originalFilename,
            String contentType,
            long size,
            InputStream content
    ) {
        validate(contentType, size);
        String name = originalFilename == null ? "" : originalFilename;
        String objectName = "products/" + UUID.randomUUID() + extensionOf(name);
        try {
            ensureBucket();
            minioClient.putObject(
                    PutObjectArgs.builder()
                            .bucket(bucket)
                            .object(objectName)
                            .stream(content, size, -1)
                            .contentType(contentType)
                            .build());
            return new UploadedCatalogImage(
                    endpoint + "/" + bucket + "/" + objectName,
                    objectName);
        } catch (Exception e) {
            throw new ImageStorageException("Không thể tải ảnh sản phẩm lên MinIO", e);
        }
    }

    private void ensureBucket() throws Exception {
        boolean exists = minioClient.bucketExists(
                BucketExistsArgs.builder().bucket(bucket).build());
        if (!exists) {
            minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
        }
        String policy = """
                {
                  "Version": "2012-10-17",
                  "Statement": [{
                    "Effect": "Allow",
                    "Principal": {"AWS": ["*"]},
                    "Action": ["s3:GetObject"],
                    "Resource": ["arn:aws:s3:::%s/*"]
                  }]
                }
                """.formatted(bucket);
        minioClient.setBucketPolicy(
                SetBucketPolicyArgs.builder().bucket(bucket).config(policy).build());
    }

    private void validate(String contentType, long size) {
        if (size <= 0) {
            throw new IllegalArgumentException("Vui lòng chọn một ảnh sản phẩm");
        }
        if (size > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("Ảnh sản phẩm không được vượt quá 10 MB");
        }
        if (contentType == null
                || !contentType.toLowerCase(Locale.ROOT).startsWith("image/")) {
            throw new IllegalArgumentException("Chỉ chấp nhận tệp hình ảnh");
        }
    }

    private String extensionOf(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0) {
            return "";
        }
        String extension = filename.substring(dot).toLowerCase(Locale.ROOT);
        return extension.matches("\\.(jpg|jpeg|png|webp|gif|avif)") ? extension : "";
    }
}
