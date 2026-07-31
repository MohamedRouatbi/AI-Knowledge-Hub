package com.aihub.shared.tenant;

import com.aihub.shared.security.HubHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Binds the tenant and correlation id for the duration of one request.
 *
 * <p>Runs very early so that everything downstream — including security and
 * any logging — already sees the right tenant. The identity headers are
 * produced by the gateway; this filter trusts them, which is only valid
 * because the gateway strips inbound {@code X-Hub-*} headers at the edge.
 */
public class TenantContextFilter extends OncePerRequestFilter implements Ordered {

    /** Just after Spring's own context filters, well before security. */
    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE + 20;

    static final String MDC_TENANT = "tenantId";
    static final String MDC_CORRELATION = "correlationId";

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        String tenantId = trimToNull(request.getHeader(HubHeaders.TENANT_ID));
        String correlationId = trimToNull(request.getHeader(HubHeaders.CORRELATION_ID));
        if (correlationId == null) {
            correlationId = UUID.randomUUID().toString();
        }

        if (tenantId != null) {
            TenantContext.set(tenantId);
            MDC.put(MDC_TENANT, tenantId);
        }
        MDC.put(MDC_CORRELATION, correlationId);

        // Echo it back so the caller can quote it in a bug report.
        response.setHeader(HubHeaders.CORRELATION_ID, correlationId);

        try {
            chain.doFilter(request, response);
        } finally {
            // Must always run: a stale tenant on a pooled or virtual thread
            // would be visible to the next request on that thread.
            TenantContext.clear();
            MDC.remove(MDC_TENANT);
            MDC.remove(MDC_CORRELATION);
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
