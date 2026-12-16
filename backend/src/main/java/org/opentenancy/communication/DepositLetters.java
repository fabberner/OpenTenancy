package org.opentenancy.communication;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.opentenancy.shared.language.DocumentLanguage;
import org.opentenancy.shared.language.Language;
import org.opentenancy.shared.language.LetterFormat;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Letters of the deposit settlement (requirement 072): the settlement and the release of the retention, to all
 * tenants of the lease in their language; archived like other letters. § 551 BGB is named only in Germany.
 */
@Component
public class DepositLetters {

    public static final String SETTLEMENT = "DEPOSIT_SETTLEMENT";
    public static final String RELEASE = "DEPOSIT_RELEASE";

    /** A deduction as the letter lists it. */
    public record Line(String reason, BigDecimal amount) {

        @Override
        public String toString() {
            return "Line[redacted]";
        }
    }

    /** What the settlement letter says; holds personal data (the IBAN). */
    public record Settlement(BigDecimal balance, List<Line> deductions, BigDecimal retention, String retentionReason,
            BigDecimal payout, String iban, boolean germany) {

        @Override
        public String toString() {
            return "Settlement[redacted]";
        }
    }

    private final LetterService letters;

    DepositLetters(LetterService letters) {
        this.letters = letters;
    }

    /** The settlement letter; returns the archived document. */
    @Transactional
    public long writeSettlement(long leaseId, Settlement s) {
        return letters.writeGenerated(leaseId, SETTLEMENT, language -> {
            LetterFormat format = DocumentLanguage.format();
            boolean german = language == Language.DE;
            Map<String, String> values = new HashMap<>();
            values.put("deposit.balance", format.money(s.balance()));
            values.put("deposit.deductions", s.deductions().isEmpty() ? (german ? "keine" : "none")
                    : s.deductions().stream().map(d -> "– " + d.reason() + ": " + format.money(d.amount()))
                            .collect(Collectors.joining("\n")));
            values.put("deposit.retention", format.money(s.retention()));
            values.put("deposit.retentionReason", s.retention().signum() == 0 || s.retentionReason() == null ? ""
                    : "(" + s.retentionReason() + ")");
            values.put("deposit.retentionNote", s.retention().signum() == 0 ? ""
                    : german ? "Den Einbehalt rechnen wir ab, sobald die ausstehende Nebenkostenabrechnung vorliegt."
                            : "We will settle the retention as soon as the pending utility statement is available.");
            values.put("deposit.payout", format.money(s.payout()));
            values.put("deposit.iban", iban(s.iban()));
            values.put("deposit.legal", s.germany() ? " (§ 551 BGB)" : "");
            values.put("deposit.backPayment", format.money(BigDecimal.ZERO));
            return values;
        });
    }

    /** The letter on the release of the retention; returns the archived document. */
    @Transactional
    public long writeRelease(long leaseId, BigDecimal retention, BigDecimal backPayment, BigDecimal payout,
            String iban) {
        return letters.writeGenerated(leaseId, RELEASE, language -> {
            LetterFormat format = DocumentLanguage.format();
            Map<String, String> values = new HashMap<>();
            values.put("deposit.retention", format.money(retention));
            values.put("deposit.backPayment", format.money(backPayment));
            values.put("deposit.payout", format.money(payout));
            values.put("deposit.iban", iban(iban));
            return values;
        });
    }

    /** The IBAN in groups of four, as printed on letters. */
    static String iban(String iban) {
        if (iban == null || iban.isBlank()) {
            return "–";
        }
        return iban.replaceAll("\\s", "").replaceAll("(.{4})(?=.)", "$1 ");
    }
}
