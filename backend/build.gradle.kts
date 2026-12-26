import com.github.jk1.license.filter.LicenseBundleNormalizer
import com.github.jk1.license.render.JsonReportRenderer
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    java
    jacoco
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.license.report)
}

group = "org.opentenancy"

// The application version (requirement 080, ADR-036): from the release tag through APP_VERSION (or -PappVersion),
// otherwise 0.0.0-dev+<commit> for local and CI builds.
val appVersion: String = providers.environmentVariable("APP_VERSION")
    .orElse(providers.gradleProperty("appVersion"))
    .getOrElse("0.0.0-dev+" + runCatching {
        providers.exec { commandLine("git", "rev-parse", "--short", "HEAD") }.standardOutput.asText.get().trim()
    }.getOrDefault("unknown"))
version = appVersion

// build-info.properties with the version for the application; without the build time, so the jar only changes with
// the version and the code.
springBoot {
    buildInfo {
        excludes = setOf("time")
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

repositories {
    mavenCentral()
}

// Separate source set for the jOOQ code generator (build tool, not part of the application).
val jooqCodegen: SourceSet = sourceSets.create("jooqCodegen")

// Java code called by Liquibase changesets (customChange, ADR-023): compiled into the application and into the
// jOOQ code generator, which applies the same changelog.
val migrationSources = "src/migration/java"
sourceSets.main { java.srcDir(migrationSources) }
jooqCodegen.java.srcDir(migrationSources)

dependencies {
    val springBootBom = platform(SpringBootPlugin.BOM_COORDINATES)

    implementation(springBootBom)
    implementation("org.springframework.boot:spring-boot-starter-webmvc")
    // Newer than the BOM of Spring Boot (fixes of Tomcat); remove once the BOM has at least this version.
    constraints {
        listOf("core", "el", "websocket").forEach {
            implementation("org.apache.tomcat.embed:tomcat-embed-$it") { version { require(libs.versions.tomcat.get()) } }
        }
    }
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-actuator")
    implementation("org.springframework.boot:spring-boot-starter-jooq")
    implementation("org.springframework.boot:spring-boot-starter-liquibase")
    // Pinned below the BOM's Liquibase 5 (Functional Source License): 4.33 is Apache 2.0 (decision 285).
    implementation(libs.liquibase.core) { version { strictly(libs.versions.liquibase.get()) } }
    implementation("org.springframework.boot:spring-boot-starter-security")
    implementation("org.springframework.boot:spring-boot-starter-mail")
    // The answers of the mail server: a refused address is not tried again (requirement 209).
    implementation("org.eclipse.angus:angus-mail")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    // Local login of the desktop app (requirement 100, ADR-041): the library only, without Spring Boot's
    // auto-configuration, so that a server installation keeps Keycloak as its only identity provider.
    implementation("org.springframework.security:spring-security-oauth2-authorization-server")
    // Argon2 password hashes of the local login (Argon2PasswordEncoder needs Bouncy Castle).
    implementation(libs.bcprov)
    implementation(libs.springdoc.openapi.webmvc.ui)
    // Document storage in S3-compatible object storage (ADR-004); the JDK HTTP client avoids Netty/Apache.
    implementation(platform(libs.aws.sdk.bom))
    implementation(platform(libs.jackson2.bom))
    implementation("software.amazon.awssdk:s3") {
        exclude(group = "software.amazon.awssdk", module = "netty-nio-client")
        exclude(group = "software.amazon.awssdk", module = "apache-client")
    }
    implementation("software.amazon.awssdk:url-connection-client")
    // Background jobs run on one instance at a time (ADR-007).
    implementation(libs.libphonenumber)
    // Password-protected ZIP files (AES-256) of the automatic export (requirement 206, ADR-063); the JDK has none.
    implementation(libs.zip4j)
    // Contact import and export (requirement 045): CSV and Excel without Apache POI.
    implementation(libs.commons.csv)
    implementation(libs.fastexcel)
    implementation(libs.fastexcel.reader)
    // Pictures (requirement 049): WebP reading and EXIF orientation; both BSD-3/Apache-2.0.
    implementation(libs.twelvemonkeys.webp)
    implementation(libs.metadata.extractor)
    implementation(libs.shedlock.spring)
    implementation(libs.shedlock.jdbc)
    // Letters as PDF from HTML templates (ADR-005); Liberation fonts are embedded (SIL Open Font License).
    implementation(libs.openhtmltopdf.pdfbox)
    // E-invoices (requirement 182, ADR-056): XRechnung (UBL, CII) and ZUGFeRD/Factur-X are read with Mustang (Apache-2.0).
    implementation(libs.mustang) {
        // Only reading is used: no PDF/A creation, visualisation or validation (FOP, Batik, preflight).
        exclude(group = "org.apache.xmlgraphics")
        exclude(group = "org.apache.pdfbox", module = "preflight")
    }
    implementation("org.thymeleaf:thymeleaf")
    runtimeOnly(libs.openpdf.fonts.extra) {
        exclude(group = "com.github.librepdf", module = "openpdf")
    }
    runtimeOnly("org.postgresql:postgresql")

    testImplementation(springBootBom)
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-security-test")
    testImplementation("org.springframework.boot:spring-boot-testcontainers")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.testcontainers:testcontainers-postgresql")
    testImplementation(libs.greenmail.junit5)
    // Architecture rules (ADR-033: callers never use the German rules directly).
    testImplementation(libs.archunit.junit5)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")

    "jooqCodegenImplementation"(springBootBom)
    "jooqCodegenImplementation"("org.jooq:jooq-codegen")
    "jooqCodegenImplementation"("org.jooq:jooq-meta")
    "jooqCodegenImplementation"(libs.liquibase.core) { version { strictly(libs.versions.liquibase.get()) } }
    "jooqCodegenImplementation"(libs.libphonenumber)
    "jooqCodegenImplementation"("org.testcontainers:testcontainers-postgresql")
    "jooqCodegenRuntimeOnly"("org.postgresql:postgresql")
    "jooqCodegenRuntimeOnly"("ch.qos.logback:logback-classic")
}

// jOOQ code generation: starts PostgreSQL via Testcontainers, applies the Liquibase changelog
// and generates the jOOQ classes from the resulting schema. Requires a running Docker daemon.
val changelogRoot = layout.projectDirectory.dir("src/main/resources")
val changelogFile = "db/changelog/db.changelog-master.xml"
val jooqOutputDir = layout.buildDirectory.dir("generated-sources/jooq")

val generateJooq = tasks.register<JavaExec>("generateJooq") {
    group = "build"
    description = "Generates jOOQ classes from the Liquibase changelog (needs Docker)."
    classpath = jooqCodegen.runtimeClasspath
    mainClass = "org.opentenancy.codegen.JooqCodegen"
    javaLauncher = javaToolchains.launcherFor(java.toolchain)
    inputs.dir(changelogRoot.dir("db/changelog"))
    inputs.dir(migrationSources)
    outputs.dir(jooqOutputDir)
    argumentProviders.add(CommandLineArgumentProvider {
        listOf(
            changelogRoot.asFile.absolutePath,
            changelogFile,
            jooqOutputDir.get().asFile.absolutePath,
        )
    })
}

sourceSets.main {
    java.srcDir(generateJooq)
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.compilerArgs.addAll(listOf("-parameters", "-Xlint:all,-processing,-serial"))
}

// Fixed name for the Docker image (backend/Dockerfile); the plain jar is not needed.
tasks.bootJar {
    archiveFileName = "app.jar"
    // License of the application (requirement 101, Q-O2).
    manifest { attributes("SPDX-License-Identifier" to "AGPL-3.0-only") }
}

tasks.jar {
    enabled = false
}

tasks.bootRun {
    // Local development: demo data (Liquibase context "dev") matching the Keycloak dev realm.
    systemProperty("spring.profiles.active", "dev")
}

// Unit tests in "test", tests with the full application context and Testcontainers (@IntegrationTest, tag
// "integration") in "integrationTest" – separate CI jobs (ADR-026); "check" and "build" run both.
tasks.withType<Test>().configureEach {
    systemProperty("user.timezone", "UTC")
    // Generated documents must carry exactly the variables their templates declare (requirement 056).
    systemProperty("app.templates.strict", "true")
    // Help pictures of the statement letter (requirement 075): -DstatementLetterImages=<folder>.
    System.getProperty("statementLetterImages")?.let { systemProperty("statementLetterImages", it) }
    // Help picture of the house rules (requirement 079): -DhouseRulesImages=<folder>.
    System.getProperty("houseRulesImages")?.let { systemProperty("houseRulesImages", it) }
    // Help picture of the stairwell notice of a circular (requirement 217): -DcircularImages=<folder>.
    System.getProperty("circularImages")?.let { systemProperty("circularImages", it) }
    // Golden texts of the generated documents (requirement 217): -DupdateGolden=true writes them instead of comparing.
    System.getProperty("updateGolden")?.let { systemProperty("updateGolden", it) }
    // Failure messages (expected and actual values) in the console, so they show up in the CI log.
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

tasks.test {
    useJUnitPlatform { excludeTags("integration") }
    finalizedBy(tasks.jacocoTestReport)
}

val integrationTest by tasks.registering(Test::class) {
    description = "Runs the integration tests (@IntegrationTest: application context with Testcontainers)."
    group = "verification"
    testClassesDirs = sourceSets.test.get().output.classesDirs
    classpath = sourceSets.test.get().runtimeClasspath
    useJUnitPlatform { includeTags("integration") }
    // Written by OpenApiSpecificationTest; declared so it is restored when test results come from the build cache.
    outputs.file(layout.projectDirectory.file("openapi.yaml"))
    shouldRunAfter(tasks.test)
    finalizedBy(tasks.jacocoTestReport)
}

tasks.check { dependsOn(integrationTest) }

tasks.jacocoTestReport {
    // Coverage of unit and integration tests together; each task reports what has run so far.
    executionData.setFrom(fileTree(layout.buildDirectory.dir("jacoco")).include("*.exec"))
    mustRunAfter(tasks.test, integrationTest)
    reports {
        xml.required = true
        html.required = true
    }
    // Generated jOOQ code is not measured.
    classDirectories.setFrom(classDirectories.files.map {
        fileTree(it) { exclude("org/opentenancy/jooq/**") }
    })
}


// Licenses of the dependencies (requirement 050, decision 147): the runtime classpath may only contain licenses of
// config/licenses/allowed-licenses.json; GPL without exception, AGPL, SSPL, BUSL and unknown licenses fail the build.
licenseReport {
    configurations = arrayOf("runtimeClasspath")
    allowedLicensesFile = file("config/licenses/allowed-licenses.json")
    filters = arrayOf(LicenseBundleNormalizer())
    renderers = arrayOf(JsonReportRenderer("licenses.json", false))
}

tasks.register("checkLicenses") {
    group = "verification"
    description = "Fails for dependencies with a forbidden or unknown license (requirement 050)."
    dependsOn(tasks.named("checkLicense"))
}

tasks.named("check") { dependsOn("checkLicenses") }

// The libraries of the main and test code for the SonarQube Java analysis (requirement 107), one path per line in
// build/sonar-libraries.txt; scripts/sonar-local.sh and the CI job pass them as sonar.java.libraries.
tasks.register("sonarLibraries") {
    group = "verification"
    description = "Writes the libraries of the main and test code for the SonarQube analysis (requirement 107)."
    val main = configurations.compileClasspath
    val test = configurations.testCompileClasspath
    val output = layout.buildDirectory.file("sonar-libraries.txt")
    inputs.files(main, test)
    outputs.file(output)
    doLast {
        output.get().asFile.writeText(
            (main.get().files + test.get().files).filter { it.name.endsWith(".jar") }.distinct()
                .joinToString("\n") { it.absolutePath } + "\n"
        )
    }
}
