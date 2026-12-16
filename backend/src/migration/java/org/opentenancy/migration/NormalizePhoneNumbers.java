package org.opentenancy.migration;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Objects;

import org.opentenancy.shared.validation.PhoneNumbers;

import liquibase.change.custom.CustomTaskChange;
import liquibase.database.Database;
import liquibase.database.jvm.JdbcConnection;
import liquibase.exception.CustomChangeException;
import liquibase.exception.ValidationErrors;
import liquibase.resource.ResourceAccessor;

/**
 * Liquibase change (changeset 0061, ADR-023): brings the phone numbers of existing contacts into the international
 * format the application stores since then. Numbers that are not valid stay unchanged; they have to be corrected the
 * next time the contact is edited. No values are logged (personal data).
 */
public class NormalizePhoneNumbers implements CustomTaskChange {

    private int changed;

    @Override
    public void execute(Database database) throws CustomChangeException {
        Connection connection = ((JdbcConnection) database.getConnection()).getUnderlyingConnection();
        try (PreparedStatement select = connection.prepareStatement(
                     "SELECT id, phone_landline, phone_mobile FROM contact"
                             + " WHERE phone_landline IS NOT NULL OR phone_mobile IS NOT NULL");
             PreparedStatement update = connection.prepareStatement(
                     "UPDATE contact SET phone_landline = ?, phone_mobile = ? WHERE id = ?");
             ResultSet rows = select.executeQuery()) {
            while (rows.next()) {
                String landline = rows.getString(2);
                String mobile = rows.getString(3);
                String newLandline = PhoneNumbers.normalize(landline);
                String newMobile = PhoneNumbers.normalize(mobile);
                if (!Objects.equals(landline, newLandline) || !Objects.equals(mobile, newMobile)) {
                    update.setString(1, newLandline);
                    update.setString(2, newMobile);
                    update.setLong(3, rows.getLong(1));
                    update.addBatch();
                    changed++;
                }
            }
            update.executeBatch();
        } catch (SQLException e) {
            throw new CustomChangeException("Normalizing phone numbers failed", e);
        }
    }

    @Override
    public String getConfirmationMessage() {
        return "Phone numbers of " + changed + " contacts normalized";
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
