package com.aihub.shared.config;

import com.aihub.shared.error.GlobalExceptionHandler;
import com.aihub.shared.tenant.TenantContextFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Guards the auto-configuration wiring itself.
 *
 * <p>Registration via {@code META-INF/spring/...AutoConfiguration.imports} fails
 * <em>silently</em> if the path or class name is wrong — the build still passes
 * and the beans simply never appear. These tests turn that into a build failure.
 */
class SharedLibraryAutoConfigurationTest {

    private final WebApplicationContextRunner webRunner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SharedLibraryAutoConfiguration.class));

    @Test
    @DisplayName("servlet apps get the tenant filter and exception handler")
    void registersBeansInServletApps() {
        webRunner.run(context -> assertThat(context)
                .hasSingleBean(TenantContextFilter.class)
                .hasSingleBean(GlobalExceptionHandler.class));
    }

    @Test
    @DisplayName("non-web apps stay clean")
    void backsOffOutsideServletApps() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SharedLibraryAutoConfiguration.class))
                .run(context -> assertThat(context)
                        .doesNotHaveBean(TenantContextFilter.class)
                        .doesNotHaveBean(GlobalExceptionHandler.class));
    }

    @Test
    @DisplayName("aihub.shared.enabled=false disables the whole auto-configuration")
    void respectsDisableFlag() {
        webRunner.withPropertyValues("aihub.shared.enabled=false")
                .run(context -> assertThat(context).doesNotHaveBean(TenantContextFilter.class));
    }

    @Test
    @DisplayName("the registration file actually lists this class")
    void isListedInAutoConfigurationImports() throws Exception {
        var resource = getClass().getClassLoader().getResource(
                "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports");

        assertThat(resource)
                .as("auto-configuration imports file must be on the classpath")
                .isNotNull();
        assertThat(resource.openStream().readAllBytes())
                .asString()
                .contains(SharedLibraryAutoConfiguration.class.getName());
    }
}
