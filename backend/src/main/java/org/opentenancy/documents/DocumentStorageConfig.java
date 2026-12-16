package org.opentenancy.documents;

import java.nio.file.Path;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.http.urlconnection.UrlConnectionHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3ClientBuilder;

/** S3 client for the document storage (ADR-004); a folder instead in the desktop app (requirement 100). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(DocumentStorageProperties.class)
class DocumentStorageConfig {

    @Bean(destroyMethod = "close")
    S3Client documentS3Client(DocumentStorageProperties properties) {
        S3ClientBuilder builder = S3Client.builder()
                .httpClientBuilder(UrlConnectionHttpClient.builder())
                .region(Region.of(properties.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(properties.accessKey(), properties.secretKey())))
                .forcePathStyle(properties.pathStyle());
        if (properties.endpoint() != null) {
            builder.endpointOverride(properties.endpoint());
        }
        return builder.build();
    }

    @Bean
    DocumentStorage documentStorage(S3Client documentS3Client, DocumentStorageProperties properties) {
        if (properties.directory() != null && !properties.directory().isBlank()) {
            return new FileSystemDocumentStorage(Path.of(properties.directory()));
        }
        S3DocumentStorage storage = new S3DocumentStorage(documentS3Client, properties.bucket());
        if (properties.createBucket()) {
            storage.createBucketIfMissing();
        }
        return storage;
    }
}
