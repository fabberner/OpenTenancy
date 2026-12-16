package org.opentenancy.accounting;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the lease an incoming payment belongs to (requirement 008, decision 29). Pure logic.
 *
 * <ol>
 *   <li>The purpose contains the lease's payment reference (M-000123).</li>
 *   <li>The sender IBAN belongs to a tenant of exactly one lease.</li>
 *   <li>The sender name contains a tenant's name and the amount equals the open amount or the monthly rent of
 *       exactly one lease.</li>
 * </ol>
 * A payment is allocated automatically only if the lease is unambiguous and the amount equals its open amount or
 * monthly rent; everything else is a suggestion.
 */
final class PaymentMatcher {

    /** Lease references M-000123 and unit account references W-000123 (ADR-020). */
    private static final Pattern REFERENCE = Pattern.compile("\\b([MW])\\s?-?\\s?(\\d{6})", Pattern.CASE_INSENSITIVE);

    private PaymentMatcher() {
    }

    /**
     * A debtor that can receive payments: a lease, or with {@code unitAccount} a WEG unit account (ADR-020; then
     * {@code leaseId} is its ID, names and IBANs are the owners', {@code monthlyRent} the house money).
     */
    record LeaseCandidate(long leaseId, String reference, List<String> tenantNames, List<String> tenantIbans,
            BigDecimal openAmount, BigDecimal monthlyRent, boolean unitAccount) {

        LeaseCandidate(long leaseId, String reference, List<String> tenantNames, List<String> tenantIbans,
                BigDecimal openAmount, BigDecimal monthlyRent) {
            this(leaseId, reference, tenantNames, tenantIbans, openAmount, monthlyRent, false);
        }

        Debtor debtor() {
            return unitAccount ? Debtor.unitAccount(leaseId) : Debtor.lease(leaseId);
        }

        @Override
        public String toString() {
            return "LeaseCandidate[leaseId=" + leaseId + ", redacted]";
        }
    }

    enum Reason {
        REFERENCE,
        IBAN,
        NAME_AND_AMOUNT
    }

    record Suggestion(LeaseCandidate lease, Reason reason) {
    }

    /** {@code automatic} only for an unambiguous lease and a matching amount. */
    record Result(List<Suggestion> suggestions, boolean automatic) {

        Long leaseId() {
            return suggestions.size() == 1 ? suggestions.getFirst().lease().leaseId() : null;
        }

        /** The debtor of an unambiguous match. */
        Debtor debtor() {
            return suggestions.size() == 1 ? suggestions.getFirst().lease().debtor() : null;
        }
    }

    static Result match(String purpose, String counterpartyName, String counterpartyIban, BigDecimal amount,
            List<LeaseCandidate> leases) {
        List<Suggestion> byReference = new ArrayList<>();
        if (purpose != null) {
            Matcher matcher = REFERENCE.matcher(purpose);
            while (matcher.find()) {
                String reference = matcher.group(1).toUpperCase(Locale.ROOT) + "-" + matcher.group(2);
                leases.stream().filter(l -> reference.equals(l.reference())).findFirst()
                        .filter(l -> byReference.stream().noneMatch(s -> s.lease() == l))
                        .ifPresent(l -> byReference.add(new Suggestion(l, Reason.REFERENCE)));
            }
        }
        List<Suggestion> suggestions = !byReference.isEmpty() ? byReference : byIban(counterpartyIban, leases);
        if (suggestions.isEmpty()) {
            suggestions = byNameAndAmount(counterpartyName, amount, leases);
        }
        boolean automatic = suggestions.size() == 1 && amountFits(amount, suggestions.getFirst().lease());
        return new Result(List.copyOf(suggestions), automatic);
    }

    private static List<Suggestion> byIban(String iban, List<LeaseCandidate> leases) {
        if (iban == null || iban.isBlank()) {
            return List.of();
        }
        String normalized = normalize(iban);
        return leases.stream().filter(l -> l.tenantIbans().stream().anyMatch(i -> normalize(i).equals(normalized)))
                .map(l -> new Suggestion(l, Reason.IBAN)).toList();
    }

    private static List<Suggestion> byNameAndAmount(String name, BigDecimal amount, List<LeaseCandidate> leases) {
        if (name == null || name.isBlank()) {
            return List.of();
        }
        String sender = name.toLowerCase(Locale.ROOT);
        return leases.stream()
                .filter(l -> l.tenantNames().stream().anyMatch(n -> nameMatches(sender, n)))
                .filter(l -> amountFits(amount, l))
                .map(l -> new Suggestion(l, Reason.NAME_AND_AMOUNT)).toList();
    }

    /** "Schulz, Jonas" matches senders like "Jonas Schulz" or "SCHULZ JONAS": every name part must occur. */
    private static boolean nameMatches(String sender, String tenantName) {
        String[] parts = tenantName.toLowerCase(Locale.ROOT).split("[,\\s]+");
        for (String part : parts) {
            if (!part.isBlank() && !sender.contains(part)) {
                return false;
            }
        }
        return parts.length > 0;
    }

    private static boolean amountFits(BigDecimal amount, LeaseCandidate lease) {
        return (lease.openAmount() != null && lease.openAmount().signum() > 0
                && amount.compareTo(lease.openAmount()) == 0)
                || (lease.monthlyRent() != null && amount.compareTo(lease.monthlyRent()) == 0);
    }

    private static String normalize(String iban) {
        return iban.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
    }
}
