package org.opentenancy;

import com.icegreen.greenmail.util.GreenMail;
import com.icegreen.greenmail.util.ServerSetupTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

/**
 * PostgreSQL and the document storage for integration tests, set up like infra/docker-compose.yml: the same init
 * scripts create the application role and the owner role, Liquibase runs as {@code ot_owner} (no superuser, ADR-061),
 * the application connects as {@code ot_app} and is therefore subject to row-level security. Documents are stored in SeaweedFS (ADR-004), emails
 * are caught by GreenMail (ADR-014).
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

    public static final String APP_USERNAME = "ot_app";
    public static final String APP_PASSWORD = "ot_app_dev_only";
    public static final String OWNER_USERNAME = "ot_owner";
    public static final String OWNER_PASSWORD = "ot_owner_dev_only";

    /** Keep in sync with infra/docker-compose.yml (ADR-004). */
    static final String SEAWEEDFS_IMAGE = "chrislusf/seaweedfs:4.59";
    private static final int S3_PORT = 8333;

    @Bean
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer("postgres:19")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../infra/postgres/init/01-app-role.sql"),
                        "/docker-entrypoint-initdb.d/01-app-role.sql")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("../infra/postgres/init/02-owner-role.sh", 0755),
                        "/docker-entrypoint-initdb.d/02-owner-role.sh")
                .withCopyFileToContainer(MountableFile.forHostPath("../infra/postgres/owner-role.sql"),
                        "/ot/owner-role.sql");
    }

    @Bean
    DynamicPropertyRegistrar databaseProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> APP_USERNAME);
            registry.add("spring.datasource.password", () -> APP_PASSWORD);
            registry.add("spring.liquibase.user", () -> OWNER_USERNAME);
            registry.add("spring.liquibase.password", () -> OWNER_PASSWORD);
        };
    }

    @Bean
    GenericContainer<?> documentStorageContainer() {
        return new GenericContainer<>(SEAWEEDFS_IMAGE)
                .withCopyFileToContainer(MountableFile.forHostPath("../infra/seaweedfs/s3.json"),
                        "/etc/seaweedfs/s3.json")
                .withCommand("server", "-s3", "-s3.config=/etc/seaweedfs/s3.json", "-dir=/data", "-volume.max=0",
                        "-master.volumeSizeLimitMB=64")
                .withExposedPorts(S3_PORT)
                .waitingFor(Wait.forHttp("/healthz").forPort(S3_PORT));
    }

    @Bean
    DynamicPropertyRegistrar documentStorageProperties(GenericContainer<?> documentStorageContainer) {
        return registry -> {
            registry.add("app.documents.storage.endpoint", () -> "http://" + documentStorageContainer.getHost()
                    + ":" + documentStorageContainer.getMappedPort(S3_PORT));
            registry.add("app.documents.storage.create-bucket", () -> "true");
        };
    }

    /** In-process SMTP server (ADR-014); tests read the received mails from it. */
    @Bean(initMethod = "start", destroyMethod = "stop")
    GreenMail greenMail() {
        return new GreenMail(ServerSetupTest.SMTP.dynamicPort());
    }

    @Bean
    DynamicPropertyRegistrar mailProperties(GreenMail greenMail) {
        return registry -> {
            registry.add("spring.mail.host", () -> "127.0.0.1");
            registry.add("spring.mail.port", () -> greenMail.getSmtp().getPort());
            // Tests run the email job themselves.
            registry.add("app.mail.dispatch-delay", () -> "PT24H");
        };
    }

    @Bean
    TestDatabase testDatabase(PostgreSQLContainer postgres) {
        return new TestDatabase(postgres);
    }
}
