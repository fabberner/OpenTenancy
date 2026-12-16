package org.opentenancy.processes;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/** The process templates shipped with the application (requirement 062, decision 184), in German and English. */
@Component
class ShippedProcessTemplates {

    /** A shipped template as written in {@code processes/shipped.json}. */
    record Shipped(String code, String objectType, String reference, Map<String, String> name,
            Map<String, String> description, List<StepDefinition> steps) {
    }

    private final Map<String, Shipped> templates = new LinkedHashMap<>();
    private final Map<String, String> hashes = new LinkedHashMap<>();
    private final ObjectMapper json;

    ShippedProcessTemplates(ObjectMapper json) {
        this.json = json;
        try (InputStream in = new ClassPathResource("processes/shipped.json").getInputStream()) {
            List<Shipped> all = json.readValue(in, new TypeReference<List<Shipped>>() { });
            for (Shipped shipped : all) {
                templates.put(shipped.code(), shipped);
                hashes.put(shipped.code(), sha256(json.writeValueAsString(shipped)));
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    List<Shipped> all() {
        return List.copyOf(templates.values());
    }

    Optional<Shipped> find(String code) {
        return Optional.ofNullable(templates.get(code));
    }

    /** Identifies the shipped version an own copy was made from (decision 158). */
    String hash(String code) {
        return hashes.get(code);
    }

    String stepsJson(List<StepDefinition> steps) {
        return json.writeValueAsString(steps);
    }

    List<StepDefinition> steps(String stepsJson) {
        return json.readValue(stepsJson, new TypeReference<List<StepDefinition>>() { });
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
