package org.opentenancy.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

/**
 * Liquibase change (ADR-023, requirement 064): reports in the update log how many properties lie outside Germany, per
 * country, because the German rules (due dates, statement deadline, HeizkostenV) are not applied to them since the
 * jurisdictions (changeset 0081). Changes nothing; logs only counts, no names and no ids. Liquibase writes the
 * confirmation message to the log once, when the changeset runs.
 */
public class ReportPropertiesOutsideGermany implements CustomTaskChange {

    private Map<String, Integer> countries = Map.of();

    @Override
    public void execute(Database database) throws CustomChangeException {
        Connection connection = ((JdbcConnection) database.getConnection()).getUnderlyingConnection();
        Map<String, Integer> counted = new LinkedHashMap<>();
        try (PreparedStatement select = connection.prepareStatement(
                     "SELECT country_code, count(*) FROM property WHERE country_code <> 'DE'"
                             + " GROUP BY country_code ORDER BY country_code");
             ResultSet rows = select.executeQuery()) {
            while (rows.next()) {
                counted.put(rows.getString(1), rows.getInt(2));
            }
        } catch (SQLException e) {
            throw new CustomChangeException("Counting the properties outside Germany failed", e);
        }
        countries = counted;
    }

    @Override
    public String getConfirmationMessage() {
        return message(countries);
    }

    /** For example "Properties outside Germany: AT 1, CH 1 (Germany-specific rules are not applied to them)". */
    static String message(Map<String, Integer> countries) {
        if (countries.isEmpty()) {
            return "Properties outside Germany: none";
        }
        return "Properties outside Germany: " + countries.entrySet().stream()
                .map(e -> e.getKey() + " " + e.getValue()).collect(Collectors.joining(", "))
                + " (Germany-specific rules are not applied to them)";
    }

    @Override
    public void setUp() {
        // Nothing to set up.
    }

    @Override
    public void setFileOpener(ResourceAccessor resourceAccessor) {
        // No files needed.
    }

    @Override
    public ValidationErrors validate(Database database) {
        return new ValidationErrors();
    }
}
