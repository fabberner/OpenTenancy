package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.opentenancy.IntegrationTest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.ResolvableType;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

/**
 * Every file the API returns goes through {@link FileResponseHeaders} (requirement 188, ADR-060): handlers return
 * files only as {@code byte[]} or {@link Resource} (also inside {@link ResponseEntity}), which the advice sees; no
 * handler streams around it or writes to the servlet response itself, except the listed pages of the desktop login
 * and the error page.
 */
@IntegrationTest
class FileResponseCoverageTest {

    /** Handlers that write pages of their own (desktop login, ADR-041; Spring's error page), no files of users. */
    private static final Set<String> OWN_PAGES = Set.of("LoginPageController", "LoginFailureHandler",
            "BasicErrorController");

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void everyFileResponseIsSeenByTheAdvice() {
        List<String> bypassing = new ArrayList<>();
        int files = 0;
        for (HandlerMethod handler : mappings.getHandlerMethods().values()) {
            String name = handler.getBeanType().getSimpleName() + "." + handler.getMethod().getName();
            ResolvableType returned = ResolvableType.forMethodReturnType(handler.getMethod());
            Class<?> body = ResponseEntity.class.equals(returned.resolve())
                    ? returned.getGeneric(0).resolve(Object.class) : returned.resolve(Object.class);
            if (byte[].class.equals(body) || Resource.class.isAssignableFrom(body)) {
                files++;
            }
            boolean writesItself = Arrays.stream(handler.getMethod().getParameterTypes())
                    .anyMatch(HttpServletResponse.class::isAssignableFrom);
            if (StreamingResponseBody.class.isAssignableFrom(body)
                    || writesItself && !OWN_PAGES.contains(handler.getBeanType().getSimpleName())) {
                bypassing.add(name);
            }
        }
        assertThat(files).as("handlers returning files").isGreaterThan(40);
        assertThat(bypassing).as("handlers that bypass the file rules").isEmpty();
    }
}
