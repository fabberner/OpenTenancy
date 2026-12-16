package org.opentenancy.paperless;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** Monetary custom fields of Paperless-ngx (requirement 165, decision 432): only EUR is taken over. */
class PaperlessBillServiceTest {

    @Test
    void euroAmountsAreTakenWithTwoDecimals() {
        assertThat(PaperlessBillService.amount("EUR357.00").value()).isEqualByComparingTo("357.00");
        assertThat(PaperlessBillService.amount("1234.56").value()).isEqualTo(new BigDecimal("1234.56"));
        assertThat(PaperlessBillService.amount("535.5").value()).isEqualTo(new BigDecimal("535.50"));
        assertThat(PaperlessBillService.amount("EUR12").value()).isEqualTo(new BigDecimal("12.00"));
    }

    @Test
    void otherCurrenciesAndUnreadableValuesAreNamedInstead() {
        PaperlessBillService.Amount dollars = PaperlessBillService.amount("USD120.00");
        assertThat(dollars.value()).isNull();
        assertThat(dollars.notTaken()).isEqualTo("USD120.00");
        assertThat(PaperlessBillService.amount("zwölf Euro").value()).isNull();
        assertThat(PaperlessBillService.amount("EUR-5.00").value()).isNull();
        assertThat(PaperlessBillService.amount("EUR0.00").value()).isNull();
    }
}
