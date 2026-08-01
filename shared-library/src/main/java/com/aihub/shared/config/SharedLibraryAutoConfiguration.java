package com.aihub.shared.config;

import com.aihub.shared.error.GlobalExceptionHandler;
import com.aihub.shared.tenant.RequireIdentityFilter;
import com.aihub.shared.tenant.TenantContextFilter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Wires the shared cross-cutting beans into any service that puts
 * {@code shared-library} on its classpath — no {@code @Import} required.
 *
 * <p>Every bean is {@link ConditionalOnMissingBean}, so an individual service
 * can override one by simply declaring its own.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnProperty(prefix = "aihub.shared", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(SharedProperties.class)
public class SharedLibraryAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public TenantContextFilter tenantContextFilter() {
        return new TenantContextFilter();
    }

    @Bean
    @ConditionalOnMissingBean
    public GlobalExceptionHandler globalExceptionHandler() {
        return new GlobalExceptionHandler();
    }

    /**
     * Only for services that sit behind the gateway; the gateway and
     * auth-service serve anonymous traffic and must leave this off.
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "aihub.shared.require-identity", name = "enabled", havingValue = "true")
    public RequireIdentityFilter requireIdentityFilter(SharedProperties properties) {
        return new RequireIdentityFilter(properties.getRequireIdentity().getPathPrefixes());
    }
}
