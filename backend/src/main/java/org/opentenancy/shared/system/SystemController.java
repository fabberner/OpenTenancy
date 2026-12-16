package org.opentenancy.shared.system;

import org.opentenancy.shared.text.Strings;
import java.util.Optional;
import java.util.regex.Pattern;

import org.opentenancy.shared.api.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The installed version (requirement 080, ADR-036) and what "About" shows (requirement 101): open without login, the
 * version, the license and the address of the source of this version (AGPL-3.0 § 13). Installations built from a fork
 * set their own source address ({@code SOURCE_URL}).
 */
@RestController
@RequestMapping(ApiPaths.BASE + "/system")
@Tag(name = "System")
class SystemController {

    /** Without build info (e.g. tests from the IDE). */
    static final String UNKNOWN = "0.0.0-dev";

    /** Release versions (decision 250); their source is the tag {@code v<version>}. */
    private static final Pattern RELEASE = Pattern.compile("\\d{4}\\.\\d{1,2}\\.\\d+(-alpha\\.\\d+)?");

    private final String version;
    private final String license;
    private final String sourceUrl;

    SystemController(ObjectProvider<BuildProperties> build, @Value("${app.license:AGPL-3.0-only}") String license,
            @Value("${app.source-url:https://github.com/fabberner/OpenTenancy}") String sourceUrl) {
        this.version = Optional.ofNullable(build.getIfAvailable()).map(BuildProperties::getVersion).orElse(UNKNOWN);
        this.license = license;
        this.sourceUrl = sourceUrl(Strings.stripTrailing(sourceUrl, '/'), version);
    }

    /** The repository at the tag of a release; the repository itself for other builds. */
    static String sourceUrl(String repository, String version) {
        return RELEASE.matcher(version).matches() ? repository + "/tree/v" + version : repository;
    }

    record SystemVersionResponse(@Schema(requiredMode = RequiredMode.REQUIRED,
            description = "Calendar version of the release, e.g. 2026.12.0-alpha.1; 0.0.0-dev+<commit> for builds "
                    + "without a release tag") String version) {
    }

    record SystemAboutResponse(
            @Schema(requiredMode = RequiredMode.REQUIRED) String version,
            @Schema(requiredMode = RequiredMode.REQUIRED,
                    description = "SPDX identifier of the license, e.g. AGPL-3.0-only")
            String license,
            @Schema(requiredMode = RequiredMode.REQUIRED, description = "The source of this version") String sourceUrl) {
    }

    @GetMapping("/about")
    @Operation(operationId = "getSystemAbout", summary = "Version, license and source address of the installation")
    SystemAboutResponse about() {
        return new SystemAboutResponse(version, license, sourceUrl);
    }

    @GetMapping("/version")
    @Operation(operationId = "getSystemVersion", summary = "The installed version")
    SystemVersionResponse version() {
        return new SystemVersionResponse(version);
    }
}
