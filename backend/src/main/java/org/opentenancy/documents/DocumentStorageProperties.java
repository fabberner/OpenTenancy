package org.opentenancy.documents;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Connection to the S3-compatible storage (ADR-004), prefix {@code app.documents.storage}.
 *
 * @param endpoint     URL of the S3 API; empty for AWS itself
 * @param region       region; S3-compatible services usually accept any value
 * @param bucket       bucket for all organizations; keys start with the organization ID
 * @param accessKey    access key
 * @param secretKey    secret key
 * @param pathStyle    path-style URLs (bucket in the path), needed by most S3-compatible services
 * @param createBucket create the bucket on start if it does not exist (local development and tests)
 * @param directory    folder for the documents instead of S3 (desktop app, requirement 100); empty: S3
 */
@ConfigurationProperties("app.documents.storage")
record DocumentStorageProperties(URI endpoint, String region, String bucket, String accessKey, String secretKey,
        boolean pathStyle, boolean createBucket, String directory) {

    @Override
    public String toString() {
        return "DocumentStorageProperties[endpoint=" + endpoint + ", bucket=" + bucket + ", directory=" + directory
                + ", secrets redacted]";
    }
}
