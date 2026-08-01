package com.aihub.shared.tenant;

import com.aihub.shared.error.ErrorCode;
import com.aihub.shared.security.HubHeaders;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/**
 * Rejects requests that did not arrive through the gateway.
 *
 * <p>Downstream services are only reachable from inside the cluster, and the
 * gateway always populates {@link HubHeaders#TENANT_ID} and
 * {@link HubHeaders#USER_ID}. A request missing them therefore either bypassed
 * the gateway or hit an unauthenticated route by mistake — both are failures,
 * and both should be a clean 401 rather than an obscure
 * {@code IllegalStateException} from {@link TenantContext#require()} deep in a
 * service call.
 *
 * <p>Defence in depth, not the primary control: the primary control is that
 * these services are not routable from outside. Disabled by default so that
 * the gateway and auth-service, which legitimately serve anonymous traffic,
 * are unaffected.
 */
public class RequireIdentityFilter extends OncePerRequestFilter implements Ordered {

    /** Just after {@link TenantContextFilter}, so the context is already bound. */
    public static final int ORDER = TenantContextFilter.ORDER + 10;

    private static final Logger log = LoggerFactory.getLogger(RequireIdentityFilter.class);

    private final List<String> protectedPathPrefixes;

    public RequireIdentityFilter(List<String> protectedPathPrefixes) {
        this.protectedPathPrefixes = List.copyOf(protectedPathPrefixes);
    }

    @Override
    public int getOrder() {
        return ORDER;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return protectedPathPrefixes.stream().noneMatch(path::startsWith);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {

        boolean hasTenant = TenantContext.get().isPresent();
        boolean hasUser = notBlank(request.getHeader(HubHeaders.USER_ID));

        if (hasTenant && hasUser) {
            chain.doFilter(request, response);
            return;
        }

        log.warn("Rejecting {} {} - missing gateway identity headers (tenant={}, user={})",
                request.getMethod(), request.getRequestURI(), hasTenant, hasUser);

        writeUnauthorized(request, response);
    }

    /**
     * Written directly rather than thrown: a servlet filter runs outside the
     * dispatcher, so {@code @RestControllerAdvice} never sees its exceptions.
     * The body still matches the platform's RFC 9457 shape.
     */
    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.UNAUTHENTICATED.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");

        String correlationId = request.getHeader(HubHeaders.CORRELATION_ID);
        String body = """
                {"type":"https://docs.ai-knowledge-hub.dev/errors/%s",\
                "title":"Unauthorized","status":%d,\
                "detail":"This endpoint must be called through the API gateway.",\
                "code":"%s","instance":"%s","timestamp":"%s"%s}"""
                .formatted(
                        ErrorCode.UNAUTHENTICATED.code(),
                        ErrorCode.UNAUTHENTICATED.status().value(),
                        ErrorCode.UNAUTHENTICATED.code(),
                        request.getRequestURI(),
                        Instant.now(),
                        correlationId == null ? "" : ",\"correlationId\":\"%s\"".formatted(correlationId));

        response.getWriter().write(body);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
