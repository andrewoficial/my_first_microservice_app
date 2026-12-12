package org.example.config;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * В профиле gui-only отключает автоконфигурации JPA, JDBC, Web и Security.
 */
public class GuiOnlyEnvironmentPostProcessor implements EnvironmentPostProcessor, Ordered {

    /** Имя источника свойств в Environment. */
    public static final String PROPERTY_SOURCE_NAME = "guiOnlyAutoConfigurationExcludes";

    private static final String GUI_ONLY_EXCLUDES = String.join(",",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.DataSourceInitializationAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration",
            "org.springframework.boot.jdbc.autoconfigure.JdbcClientAutoConfiguration",
            "org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration",
            "org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration",
            "org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration",
            "org.springframework.boot.webmvc.autoconfigure.error.ErrorMvcAutoConfiguration",
            "org.springframework.boot.thymeleaf.autoconfigure.ThymeleafAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration"
    );

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (!isGuiOnly(environment)) {
            return;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("spring.autoconfigure.exclude", GUI_ONLY_EXCLUDES);
        map.put("spring.sql.init.mode", "never");
        environment.getPropertySources().addFirst(new MapPropertySource(PROPERTY_SOURCE_NAME, map));
        System.out.println("[GuiOnlyEnvironmentPostProcessor] gui-only: "
                + "excluded JPA/DataSource/Validation/WebMvc/Security auto-config");
    }

    private static boolean isGuiOnly(ConfigurableEnvironment environment) {
        return Arrays.asList(environment.getActiveProfiles()).contains("gui-only")
                || (environment.getActiveProfiles().length == 0
                && Arrays.asList(environment.getDefaultProfiles()).contains("gui-only"));
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }
}
