package org.opentenancy.shared.logging;

import java.util.Arrays;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** One line when the application is ready: version, profiles and installation mode (requirement 128). */
@Component
class StartupLog {

    private static final Logger LOG = LoggerFactory.getLogger(StartupLog.class);

    private final ObjectProvider<BuildProperties> build;
    private final Environment environment;
    private final String mode;

    StartupLog(ObjectProvider<BuildProperties> build, Environment environment,
            @Value("${app.installation.mode:development}") String mode) {
        this.build = build;
        this.environment = environment;
        this.mode = mode;
    }

    @EventListener(ApplicationReadyEvent.class)
    void ready() {
        BuildProperties properties = build.getIfAvailable();
        LOG.info("OpenTenancy {} ready (profiles {}, installation mode {})",
                properties == null ? "development build" : properties.getVersion(),
                Arrays.toString(environment.getActiveProfiles()), mode);
    }
}
