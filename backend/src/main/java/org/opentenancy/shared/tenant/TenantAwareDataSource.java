package org.opentenancy.shared.tenant;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.OptionalLong;

import javax.sql.DataSource;

import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Sets the PostgreSQL settings {@code app.tenant_id}, {@code app.user_id} and {@code app.portal_account_id} on every connection
 * checkout to the values of the {@link TenantContext}, or to empty values if nothing is bound.
 *
 * <p>Because the values are overwritten on every checkout, a pooled connection never carries the
 * tenant or user of a previous request. Row-level security policies read the tenant via
 * {@code current_tenant_id()}, the audit triggers read the user via {@code current_app_user_id()} and the portal account via
 * {@code current_portal_account_id()}.
 */
public class TenantAwareDataSource extends DelegatingDataSource {

    private static final String SET_CONTEXT =
            "SELECT set_config('app.tenant_id', ?, false), set_config('app.user_id', ?, false), "
                    + "set_config('app.portal_account_id', ?, false)";

    public TenantAwareDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        return bindContext(super.getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return bindContext(super.getConnection(username, password));
    }

    private static Connection bindContext(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(SET_CONTEXT)) {
            statement.setString(1, asSetting(TenantContext.currentTenant()));
            statement.setString(2, asSetting(TenantContext.currentUser()));
            statement.setString(3, asSetting(TenantContext.currentPortalAccount()));
            statement.execute();
            return connection;
        } catch (SQLException | RuntimeException e) {
            connection.close();
            throw e;
        }
    }

    private static String asSetting(OptionalLong value) {
        return value.isPresent() ? Long.toString(value.getAsLong()) : "";
    }
}
