package org.opentenancy.portal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.opentenancy.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * No portal endpoint can be added without an isolation test (ADR-019): every mapping under {@code /api/v1/portal}
 * must be listed in {@link PortalIsolationIntegrationTest#COVERED}, and the list contains no stale entries.
 */
@IntegrationTest
class PortalScopeCoverageTest {

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyPortalEndpointIsCoveredByAnIsolationTest() {
        Set<String> endpoints = new HashSet<>();
        mappings.getHandlerMethods().keySet().forEach(info -> info.getPatternValues().stream()
                .filter(pattern -> pattern.startsWith("/api/v1/portal/"))
                .forEach(pattern -> info.getMethodsCondition().getMethods()
                        .forEach(method -> endpoints.add(method.name() + " " + pattern))));

        assertThat(endpoints).isNotEmpty().containsExactlyInAnyOrderElementsOf(PortalIsolationIntegrationTest.COVERED);
    }
}
