package org.opentenancy.shared.logging;

import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * {@code LOG_FORMAT=json} switches the console log to JSON in the Elastic Common Schema for log collectors (decision
 * 369); without it the log stays readable text. Runs before the logging system starts.
 */
public class LogFormatEnvironment implements EnvironmentPostProcessor {

    static final String VARIABLE = "LOG_FORMAT";
    static final String PROPERTY = "logging.structured.format.console";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if ("json".equalsIgnoreCase(environment.getProperty(VARIABLE, "").trim())) {
            environment.getPropertySources().addFirst(new MapPropertySource("logFormat", Map.of(PROPERTY, "ecs")));
        }
    }
}
