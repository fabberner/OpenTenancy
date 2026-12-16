package org.opentenancy.shared.process;

/**
 * A function was used for an object (requirement 062, ADR-030), published after the change by the module that owns
 * the function, e.g. {@code WRITE_LETTER} with the template code for a lease. The processes module completes the first
 * open step of a running process on the same object whose action matches. Holds no personal data.
 *
 * @param action the action kind, e.g. {@code WRITE_LETTER}, {@code HANDOVER}, {@code TICKET_DONE}
 * @param param the parameter of the action (template code, protocol kind, document category, …), or null
 */
public record ProcessSignal(String action, String param, Long propertyId, Long unitId, Long leaseId, Long ticketId,
        String resultType, Long resultId, Long saleId) {

    public ProcessSignal(String action, String param, Long propertyId, Long unitId, Long leaseId, Long ticketId,
            String resultType, Long resultId) {
        this(action, param, propertyId, unitId, leaseId, ticketId, resultType, resultId, null);
    }

    /** A function used for a sale (requirement 063), e.g. the land register date was entered. */
    public static ProcessSignal sale(String action, String param, long saleId, long propertyId, String resultType,
            Long resultId) {
        return new ProcessSignal(action, param, propertyId, null, null, null, resultType, resultId, saleId);
    }

    public static ProcessSignal lease(String action, String param, long leaseId, String resultType, Long resultId) {
        return new ProcessSignal(action, param, null, null, leaseId, null, resultType, resultId);
    }

    public static ProcessSignal property(String action, String param, long propertyId, String resultType,
            Long resultId) {
        return new ProcessSignal(action, param, propertyId, null, null, null, resultType, resultId);
    }

    public static ProcessSignal ticket(String action, String param, long ticketId, Long propertyId, Long unitId) {
        return new ProcessSignal(action, param, propertyId, unitId, null, ticketId, "TICKET", ticketId);
    }
}
