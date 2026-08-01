package com.aihub.shared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "aihub.shared")
public class SharedProperties {

    /** Master switch for everything shared-library auto-configures. */
    private boolean enabled = true;

    private final RequireIdentity requireIdentity = new RequireIdentity();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public RequireIdentity getRequireIdentity() {
        return requireIdentity;
    }

    public static class RequireIdentity {

        /**
         * Reject requests lacking gateway identity headers.
         *
         * <p>Off by default: the gateway and auth-service legitimately serve
         * anonymous traffic. Downstream services should turn it on.
         */
        private boolean enabled = false;

        /** Only these path prefixes are guarded; actuator stays reachable. */
        private List<String> pathPrefixes = List.of("/api/");

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public List<String> getPathPrefixes() {
            return pathPrefixes;
        }

        public void setPathPrefixes(List<String> pathPrefixes) {
            this.pathPrefixes = pathPrefixes;
        }
    }
}
