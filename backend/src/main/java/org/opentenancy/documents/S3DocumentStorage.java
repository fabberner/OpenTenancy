package org.opentenancy.documents;

import java.io.InputStream;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

/** Stores file contents in one bucket of an S3-compatible storage (ADR-004). */
class S3DocumentStorage implements DocumentStorage {

    private static final Logger LOG = LoggerFactory.getLogger(S3DocumentStorage.class);

    private final S3Client s3;
    private final String bucket;

    S3DocumentStorage(S3Client s3, String bucket) {
        this.s3 = s3;
        this.bucket = bucket;
    }

    /** Creates the bucket if it does not exist yet (local development and tests). */
    void createBucketIfMissing() {
        try {
            s3.headBucket(request -> request.bucket(bucket));
        } catch (NoSuchBucketException _) {
            LOG.info("Creating document bucket {}", bucket);
            s3.createBucket(request -> request.bucket(bucket));
        }
    }

    @Override
    public void put(String key, InputStream content, long length, String contentType) {
        try {
            s3.putObject(request -> request.bucket(bucket).key(key).contentType(contentType).contentLength(length),
                    RequestBody.fromInputStream(content, length));
        } catch (SdkException e) {
            throw logged("put", e);
        }
    }

    @Override
    public InputStream get(String key) {
        try {
            return s3.getObject(request -> request.bucket(bucket).key(key));
        } catch (SdkException e) {
            throw logged("get", e);
        }
    }

    @Override
    public Optional<InputStream> find(String key) {
        try {
            return Optional.of(s3.getObject(request -> request.bucket(bucket).key(key)));
        } catch (NoSuchKeyException _) {
            return Optional.empty();
        }
    }

    @Override
    public void delete(String key) {
        try {
            s3.deleteObject(request -> request.bucket(bucket).key(key));
        } catch (SdkException e) {
            throw logged("delete", e);
        }
    }

    /** Storage errors are warnings with the operation and the error type (requirement 128). */
    private static SdkException logged(String operation, SdkException e) {
        LOG.warn("Document storage {} failed: {}", operation, e.getClass().getSimpleName());
        return e;
    }
}
