package org.opentenancy.metering;

/**
 * A failed call to a metering company. Only the kind is kept, never the response body, which could echo anything.
 */
final class MeteringProblem extends RuntimeException {

    enum Kind {
        /** No connection or a timeout. */
        UNREACHABLE,
        /** 401: user, password or client credentials are wrong. */
        UNAUTHORIZED,
        /** 403: no permission for these data. */
        FORBIDDEN,
        /** 501: the company does not offer this operation. */
        NOT_SUPPORTED,
        /** 5xx or another unexpected status. */
        SERVER_ERROR,
        /** The answer does not follow the specification. */
        INVALID_RESPONSE
    }

    private final Kind kind;

    MeteringProblem(Kind kind) {
        super("Metering service: " + kind);
        this.kind = kind;
    }

    Kind kind() {
        return kind;
    }
}
