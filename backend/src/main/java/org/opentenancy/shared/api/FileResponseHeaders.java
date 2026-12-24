package org.opentenancy.shared.api;

import java.nio.charset.Charset;
import java.util.List;

import org.springframework.core.MethodParameter;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * Rules for every file the API returns (requirement 188, ADR-060): files are served from the origin of the application,
 * so none of them may run as a page of it. Every {@code byte[]} and {@link Resource} body gets
 * {@code X-Content-Type-Options: nosniff} and a sandbox policy; only pictures (JPEG, PNG, WebP) and PDFs may be shown
 * inline, everything else becomes a download. Endpoints keep setting their own file name and disposition; this only
 * tightens them, also for endpoints added later.
 */
@RestControllerAdvice
public class FileResponseHeaders implements ResponseBodyAdvice<Object> {

    /** The policy of every file response: no scripts, no resources, a unique origin. */
    public static final String CONTENT_SECURITY_POLICY = "default-src 'none'; sandbox";

    /** Types a browser may show inline (decision 546). */
    static final List<MediaType> INLINE_TYPES = List.of(MediaType.IMAGE_JPEG, MediaType.IMAGE_PNG,
            MediaType.parseMediaType("image/webp"), MediaType.APPLICATION_PDF);

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
            Class<? extends HttpMessageConverter<?>> selectedConverterType, ServerHttpRequest request,
            ServerHttpResponse response) {
        if (body instanceof byte[] || body instanceof Resource) {
            apply(response.getHeaders(), selectedContentType);
        }
        return body;
    }

    /** Sets the headers of a file response of the given type. */
    static void apply(HttpHeaders headers, MediaType type) {
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Content-Security-Policy", CONTENT_SECURITY_POLICY);
        if (inline(type)) {
            return;
        }
        ContentDisposition current = headers.getContentDisposition();
        if (current.isAttachment()) {
            return;
        }
        ContentDisposition.Builder attachment = ContentDisposition.attachment();
        if (current.getFilename() != null) {
            Charset charset = current.getCharset();
            attachment = charset == null ? attachment.filename(current.getFilename())
                    : attachment.filename(current.getFilename(), charset);
        }
        headers.setContentDisposition(attachment.build());
    }

    static boolean inline(MediaType type) {
        return type != null && INLINE_TYPES.stream().anyMatch(allowed -> allowed.equalsTypeAndSubtype(type));
    }
}
