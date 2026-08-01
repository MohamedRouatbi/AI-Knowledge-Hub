package com.aihub.gateway.filter;

import com.aihub.shared.security.HubHeaders;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the single invariant the whole trust model rests on (ADR 0002).
 *
 * <p>Downstream services believe {@code X-Hub-Tenant-Id} without checking the
 * JWT. If a client can set that header themselves, they can read any tenant's
 * data. These tests are the thing standing between that bug and production.
 */
class InternalHeaderStripFilterTest {

    private final InternalHeaderStripFilter filter = new InternalHeaderStripFilter();

    /** Captures whatever request the filter passes down the chain. */
    private static final class CapturingChain implements WebFilterChain {
        private ServerWebExchange captured;

        @Override
        public Mono<Void> filter(ServerWebExchange exchange) {
            this.captured = exchange;
            return Mono.empty();
        }

        HttpHeaders headers() {
            return captured.getRequest().getHeaders();
        }
    }

    private HttpHeaders runWith(MockServerHttpRequest request) {
        CapturingChain chain = new CapturingChain();
        filter.filter(MockServerWebExchange.from(request), chain).block();
        return chain.headers();
    }

    @Test
    @DisplayName("a spoofed tenant header is removed before anything downstream sees it")
    void stripsSpoofedTenantHeader() {
        HttpHeaders headers = runWith(MockServerHttpRequest.get("/api/v1/documents")
                .header(HubHeaders.TENANT_ID, "victim-tenant")
                .build());

        assertThat(headers.headerNames()).doesNotContain(HubHeaders.TENANT_ID);
    }

    @Test
    @DisplayName("spoofed user and role headers are removed")
    void stripsSpoofedIdentityHeaders() {
        HttpHeaders headers = runWith(MockServerHttpRequest.get("/api/v1/documents")
                .header(HubHeaders.USER_ID, "00000000-0000-0000-0000-000000000001")
                .header(HubHeaders.ROLES, "OWNER,ADMIN")
                .build());

        assertThat(headers.headerNames())
                .doesNotContain(HubHeaders.USER_ID)
                .doesNotContain(HubHeaders.ROLES);
    }

    @Test
    @DisplayName("header matching is case-insensitive - HTTP header names are")
    void stripsRegardlessOfCasing() {
        HttpHeaders headers = runWith(MockServerHttpRequest.get("/api/v1/documents")
                .header("x-hub-tenant-id", "victim-tenant")
                .header("X-HUB-USER-ID", "attacker")
                .build());

        assertThat(headers.headerNames())
                .as("a lowercased spoof must not slip through")
                .noneMatch(name -> name.toLowerCase().startsWith("x-hub-tenant")
                        || name.toLowerCase().startsWith("x-hub-user"));
    }

    @Test
    @DisplayName("the correlation id is preserved - it carries no authority")
    void keepsClientSuppliedCorrelationId() {
        HttpHeaders headers = runWith(MockServerHttpRequest.get("/api/v1/documents")
                .header(HubHeaders.CORRELATION_ID, "client-trace-123")
                .build());

        assertThat(headers.getFirst(HubHeaders.CORRELATION_ID)).isEqualTo("client-trace-123");
    }

    @Test
    @DisplayName("ordinary headers are untouched")
    void leavesUnrelatedHeadersAlone() {
        HttpHeaders headers = runWith(MockServerHttpRequest.get("/api/v1/documents")
                .header(HttpHeaders.AUTHORIZATION, "Bearer token-value")
                .header(HttpHeaders.ACCEPT, "application/json")
                .header("X-Request-Source", "web")
                .build());

        assertThat(headers.getFirst(HttpHeaders.AUTHORIZATION)).isEqualTo("Bearer token-value");
        assertThat(headers.getFirst(HttpHeaders.ACCEPT)).isEqualTo("application/json");
        assertThat(headers.getFirst("X-Request-Source")).isEqualTo("web");
    }

    @Test
    @DisplayName("the filter runs before Spring Security, not after")
    void runsAtHighestPrecedence() {
        // If this ever regresses, security and the routing filters could observe
        // spoofed headers before they are removed.
        var order = InternalHeaderStripFilter.class.getAnnotation(org.springframework.core.annotation.Order.class);
        assertThat(order).isNotNull();
        assertThat(order.value()).isEqualTo(org.springframework.core.Ordered.HIGHEST_PRECEDENCE);
    }
}
