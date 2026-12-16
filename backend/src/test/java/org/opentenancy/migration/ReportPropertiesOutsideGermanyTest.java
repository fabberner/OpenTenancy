package org.opentenancy.migration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.opentenancy.jooq.Tables.PROPERTY;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import org.junit.jupiter.api.Test;
import org.opentenancy.IntegrationTest;
import org.opentenancy.TestDatabase;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Changeset 0179 (requirement 225, L85): the update log counts the properties outside Germany per country. */
@IntegrationTest
class ReportPropertiesOutsideGermanyTest {

    @Autowired
    private TestDatabase database;

    @Autowired
    private PostgreSQLContainer postgres;

    @Test
    void countsThePropertiesOutsideGermanyByCountryWithoutNames() throws Exception {
        // The test database is shared: the counts of other tests' properties stay, ours come on top.
        String before = run();
        long tenant = database.createOrganization("Jurisdictions " + System.nanoTime());
        property(tenant, "Haus am Kahlenberg", "AT");
        property(tenant, "Chalet Seefeld", "CH");
        property(tenant, "Wohnhaus Lindenhof", "DE");

        String after = run();

        assertThat(count(after, "AT")).isEqualTo(count(before, "AT") + 1);
        assertThat(count(after, "CH")).isEqualTo(count(before, "CH") + 1);
        assertThat(after).startsWith("Properties outside Germany: ")
                .endsWith(" (Germany-specific rules are not applied to them)")
                .doesNotContain("DE ").doesNotContain("Kahlenberg").doesNotContain("Seefeld")
                .doesNotContain(Long.toString(tenant));
    }

    @Test
    void theMessageListsTheCountriesInOrder() {
        assertThat(ReportPropertiesOutsideGermany.message(Map.of())).isEqualTo("Properties outside Germany: none");
        assertThat(ReportPropertiesOutsideGermany.message(new java.util.LinkedHashMap<>(Map.of("AT", 1))))
                .isEqualTo("Properties outside Germany: AT 1 (Germany-specific rules are not applied to them)");
    }

    private String run() throws Exception {
        try (Connection connection = DriverManager.getConnection(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())) {
            var liquibaseDatabase = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            ReportPropertiesOutsideGermany change = new ReportPropertiesOutsideGermany();
            change.execute(liquibaseDatabase);
            return change.getConfirmationMessage();
        }
    }

    private static int count(String message, String country) {
        Matcher matcher = Pattern.compile("\\b" + country + " (\\d+)").matcher(message);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 0;
    }

    private void property(long tenant, String name, String country) {
        database.asOwner().insertInto(PROPERTY)
                .set(PROPERTY.TENANT_ID, tenant)
                .set(PROPERTY.NAME, name)
                .set(PROPERTY.STREET, "Hauptstraße")
                .set(PROPERTY.HOUSE_NUMBER, "1")
                .set(PROPERTY.ZIP_CODE, "1010")
                .set(PROPERTY.CITY, "Wien")
                .set(PROPERTY.COUNTRY_CODE, country)
                .execute();
    }
}
