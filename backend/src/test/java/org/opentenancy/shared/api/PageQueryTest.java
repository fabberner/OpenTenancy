package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PageQueryTest {

    @Test
    void appliesDefaults() {
        PageQuery query = new PageQuery(null, null, null, "  ");

        assertThat(query.page()).isZero();
        assertThat(query.size()).isEqualTo(PageQuery.DEFAULT_SIZE);
        assertThat(query.q()).isNull();
        assertThat(query.containsPattern()).isNull();
        assertThat(query.offset()).isZero();
    }

    @Test
    void computesTheOffset() {
        assertThat(new PageQuery(3, 25, null, null).offset()).isEqualTo(75);
    }

    @Test
    void searchTextMatchesLiterallyInsideLike() {
        PageQuery query = new PageQuery(null, null, null, " 50%_Rabatt\\ ");

        assertThat(query.q()).isEqualTo("50%_Rabatt\\");
        assertThat(query.containsPattern()).isEqualTo("%50\\%\\_Rabatt\\\\%");
    }
}
