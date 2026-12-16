package org.opentenancy.shared.tenant;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Binds the tenant and the authenticated user for the rest of the request. Registered in the
 * security filter chain directly after bearer token authentication; not a servlet filter bean.
 */
public class TenantContextFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (!(SecurityContextHolder.getContext().getAuthentication() instanceof TenantAuthentication auth)) {
            chain.doFilter(request, response);
            return;
        }
        try {
            ScopedValue.CallableOp<Void, Exception> rest = () -> {
                chain.doFilter(request, response);
                return null;
            };
            if (auth.portalAccountId() != null) {
                TenantContext.callAsPortalAccount(auth.tenantId(), auth.portalAccountId(), rest);
            } else if (auth.actingUserId() != null) {
                TenantContext.callAsUser(auth.tenantId(), auth.actingUserId(), rest);
            } else {
                TenantContext.callWithTenant(auth.tenantId(), rest);
            }
        } catch (IOException | ServletException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new ServletException(e);
        }
    }
}
