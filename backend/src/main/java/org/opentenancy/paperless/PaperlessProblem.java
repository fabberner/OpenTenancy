package org.opentenancy.paperless;

/** A problem talking to Paperless-ngx; carries only its kind, never what the server answered (ADR-050). */
class PaperlessProblem extends RuntimeException {

    enum Kind {
        /** The token was refused (401, 403). */
        AUTHENTICATION,
        /** Not reachable: host, port, TLS, timeout. */
        CONNECTION,
        /** Not a Paperless-ngx 3.x: no or an old API version, or a redirect to a login page. */
        VERSION,
        /** The document or object no longer exists. */
        NOT_FOUND,
        /** Any other error answer. */
        OTHER
    }

    private final Kind kind;

    PaperlessProblem(Kind kind) {
        super("Paperless-ngx: " + kind.name().toLowerCase(), null, false, false);
        this.kind = kind;
    }

    Kind kind() {
        return kind;
    }
}
