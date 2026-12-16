package org.opentenancy.shared.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.jooq.impl.DSL.field;

import java.util.Map;

import org.jooq.Field;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.ErrorResponseException;

class SortOptionsTest {

    private static final Field<Long> ID = field("id", Long.class);
    private static final Field<String> NAME = field("name", String.class);
    private static final Field<String> CITY = field("city", String.class);

    private final SortOptions options = SortOptions.of(Map.of("id", ID, "name", NAME, "city", CITY), "name", ID);

    @Test
    void usesTheDefaultSortWithTieBreaker() {
        assertThat(options.orderBy(null)).containsExactly(NAME.asc(), ID.asc());
        assertThat(options.orderBy(" ")).containsExactly(NAME.asc(), ID.asc());
    }

    @Test
    void sortsAscendingOrDescending() {
        assertThat(options.orderBy("city")).containsExactly(CITY.asc(), ID.asc());
        assertThat(options.orderBy("city,asc")).containsExactly(CITY.asc(), ID.asc());
        assertThat(options.orderBy("city,DESC")).containsExactly(CITY.desc(), ID.asc());
    }

    @Test
    void doesNotRepeatTheTieBreaker() {
        assertThat(options.orderBy("id,desc")).containsExactly(ID.desc());
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown", "name,up", "name,asc,desc", "name;DROP TABLE x", ",desc"})
    void rejectsUnsupportedValues(String sort) {
        assertThatThrownBy(() -> options.orderBy(sort))
                .isInstanceOfSatisfying(ErrorResponseException.class, e -> {
                    assertThat(e.getStatusCode().value()).isEqualTo(400);
                    assertThat(e.getBody().getProperties()).containsEntry("code", ProblemCodes.INVALID_SORT);
                });
    }

    @Test
    void defaultMustBeSortable() {
        Map<String, Field<?>> fields = Map.of("id", ID);
        assertThatThrownBy(() -> SortOptions.of(fields, "name", ID))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
