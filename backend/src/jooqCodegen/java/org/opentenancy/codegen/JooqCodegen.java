package org.opentenancy.codegen;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;

import liquibase.Scope;
import liquibase.command.CommandScope;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.DirectoryResourceAccessor;
import org.jooq.codegen.GenerationTool;
import org.jooq.meta.jaxb.Configuration;
import org.jooq.meta.jaxb.Generate;
import org.jooq.meta.jaxb.Generator;
import org.jooq.meta.jaxb.Jdbc;
import org.jooq.meta.jaxb.Target;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Build-time tool: starts PostgreSQL in a container, applies the Liquibase changelog and
 * generates jOOQ classes from the resulting schema.
 *
 * <p>Arguments: {@code <changelog root dir> <changelog file relative to root> <output dir>}
 */
public final class JooqCodegen {

    /** Same major version as infra/docker-compose.yml and the integration tests. */
    static final String POSTGRES_IMAGE = "postgres:19";

    private static final String TARGET_PACKAGE = "org.opentenancy.jooq";
    private static final String SCHEMA = "public";

    /** Liquibase logs via java.util.logging; keep a strong reference so the level is not lost. */
    private static final java.util.logging.Logger LIQUIBASE_LOGGER = java.util.logging.Logger.getLogger("liquibase");

    private JooqCodegen() {
    }

    public static void main(String[] args) throws Exception {
        LIQUIBASE_LOGGER.setLevel(java.util.logging.Level.WARNING);
        if (args.length != 3) {
            throw new IllegalArgumentException(
                    "Usage: JooqCodegen <changelogRootDir> <changelogFile> <outputDir>");
        }
        Path changelogRoot = Path.of(args[0]);
        String changelogFile = args[1];
        Path outputDir = Path.of(args[2]);

        try (PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE)) {
            postgres.start();
            applyLiquibase(postgres, changelogRoot, changelogFile);
            generateJooq(postgres, outputDir);
        }
    }

    private static void applyLiquibase(PostgreSQLContainer postgres, Path changelogRoot, String changelogFile)
            throws Exception {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
             DirectoryResourceAccessor resourceAccessor = new DirectoryResourceAccessor(changelogRoot)) {
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            Scope.child(Scope.Attr.resourceAccessor, resourceAccessor, () ->
                    new CommandScope("update")
                            .addArgumentValue("changelogFile", changelogFile)
                            .addArgumentValue("database", database)
                            .execute());
        }
    }

    private static void generateJooq(PostgreSQLContainer postgres, Path outputDir) throws Exception {
        GenerationTool.generate(new Configuration()
                .withJdbc(new Jdbc()
                        .withDriver("org.postgresql.Driver")
                        .withUrl(postgres.getJdbcUrl())
                        .withUser(postgres.getUsername())
                        .withPassword(postgres.getPassword()))
                .withGenerator(new Generator()
                        .withDatabase(new org.jooq.meta.jaxb.Database()
                                .withName("org.jooq.meta.postgres.PostgresDatabase")
                                .withInputSchema(SCHEMA)
                                .withExcludes("databasechangelog|databasechangeloglock"))
                        .withGenerate(new Generate()
                                .withJavaTimeTypes(true)
                                .withRecords(true)
                                .withPojos(false)
                                .withDaos(false)
                                .withFluentSetters(true))
                        .withTarget(new Target()
                                .withPackageName(TARGET_PACKAGE)
                                .withDirectory(outputDir.toString())
                                .withClean(true))));
    }
}
