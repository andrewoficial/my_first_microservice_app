package org.example;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Properties;
import javax.swing.SwingUtilities;

import lombok.extern.slf4j.Slf4j;
import org.example.bootstrap.ApplicationGraph;
import org.example.bootstrap.RestartCoordinator;
import org.example.core.MainLeftPanelStateCollection;
import org.example.gui.main.MainWindow;
import org.example.gui.theme.ThemeManager;
import org.example.plugins.FilePluginStateStore;
import org.example.plugins.PluginFolderScanner;
import org.example.plugins.PluginListing;
import org.example.plugins.PluginManager;
import org.example.plugins.PluginStateStore;
import org.example.services.settings.AppTheme;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;


/**
 * Component scan is intentionally narrow: {@code device} (~88) and most of {@code gui} (~180)
 * have no Spring stereotypes — scanning them only wastes startup time (ASM over .class files).
 * The two GUI beans live under {@code gui} and are registered via {@link Import}.
 */
@SpringBootApplication(scanBasePackages = {"org.example.services", "org.example.transport", "org.example.web"})
@Import({MainLeftPanelStateCollection.class})
@Slf4j
public class Main {
    private static ConfigurableApplicationContext context;
    private static ApplicationGraph appGraph;
    private static MainWindow mainWindow = null;
    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "false"); // Устанавливаем GUI-режим
        // Skip Spring's BackgroundPreinitializer (e.g. Hibernate Validator warmup) on startup.
        // gui-only excludes ValidationAutoConfiguration, but preinit still touches the classpath.
        System.setProperty("spring.backgroundpreinitializer.ignore", "true");

        String startupProfile = readStartupProfile();
        log.info("Профиль запуска: {}", startupProfile);
        log.info("Component scan: org.example.services, transport, web (+ Import: MainLeftPanelStateCollection)");

        // gui-only excludes (JPA/Hikari/Security/Web) are applied by GuiOnlyEnvironmentPostProcessor
        // — Spring Boot 4 package names + early Environment hook. Do not use Boot 2/3 class names
        // or builder.properties(String...) without "key=value" form; both silently fail.
        context = new SpringApplicationBuilder(Main.class)
                .profiles(startupProfile)
                .run(args);

        ApplicationGraph startupGraph = ApplicationGraph.from(context);
        appGraph = startupGraph;
        logPlugins(startupGraph.properties().getVersion());
        ThemeManager.apply(AppTheme.fromKey(startupGraph.properties().getGuiTheme()));
        SwingUtilities.invokeLater(() -> mainWindow = new MainWindow(
                startupGraph.properties(),
                startupGraph.settingsService(),
                startupGraph.anyPoolService(),
                startupGraph.leftPanelStateCollection(),
                startupGraph.connectionSettingsService(),
                startupGraph.serialLifecycleService(),
                startupGraph.bleLifecycleService(),
                startupGraph.bleTerminalService(),
                startupGraph.hidLifecycleService(),
                startupGraph.hidMonitorService(),
                startupGraph.commandCatalogService(),
                startupGraph.tabRedirectService(),
                startupGraph.webSocketLifecycleService(),
                startupGraph.vegaConsoleService(),
                startupGraph.customRulesService(),
                startupGraph.acu10fdService(),
                startupGraph.pollingService(),
                startupGraph.tabService(),
                startupGraph.answerStorage(),
                startupGraph.graphDataRepository(),
                startupGraph.updateCheckService(),
                startupGraph.launcherUpdateCheckService()
        ));
    }

    public static void restart(String newProfile) {
        String savedPort = (mainWindow != null && context != null && context.isActive() && appGraph != null)
                ? appGraph.properties().getPrt() : "8080";

        context = RestartCoordinator.restart(context, Main.class, newProfile, savedPort);
        ApplicationGraph restartedGraph = ApplicationGraph.from(context);
        appGraph = restartedGraph;
        logPlugins(restartedGraph.properties().getVersion());

        if (mainWindow != null) {
            SwingUtilities.invokeLater(() -> mainWindow.updateServices(
                    restartedGraph.properties(),
                    restartedGraph.settingsService(),
                    restartedGraph.anyPoolService(),
                    restartedGraph.leftPanelStateCollection(),
                    restartedGraph.answerStorage(),
                    restartedGraph.graphDataRepository(),
                    restartedGraph.serialLifecycleService(),
                    restartedGraph.bleLifecycleService(),
                    restartedGraph.bleTerminalService(),
                    restartedGraph.hidLifecycleService(),
                    restartedGraph.hidMonitorService(),
                    restartedGraph.commandCatalogService(),
                    restartedGraph.tabRedirectService(),
                    restartedGraph.webSocketLifecycleService(),
                    restartedGraph.vegaConsoleService(),
                    restartedGraph.customRulesService(),
                    restartedGraph.acu10fdService()
            ));
        }
    }

    /** Текущий профиль для UI-индикаторов: gui-only, srv-offline или srv-online. */
    public static String activeProfile() {
        if (context == null || !context.isActive()) {
            return "gui-only";
        }
        String[] profiles = context.getEnvironment().getActiveProfiles();
        return profiles.length == 0 ? "gui-only" : String.join(",", profiles);
    }

    /**
     * Активный Spring-контекст или {@code null}, если он ещё не поднят либо уже
     * закрыт. Нужен UI-панелям, которые читают данные запущенного сервера
     * (например, список пользователей из БД).
     */
    public static ApplicationContext activeContext() {
        return context != null && context.isActive() ? context : null;
    }

    private static void logPlugins(String hostVersion) {
        PluginStateStore stateStore = new FilePluginStateStore(
                FilePluginStateStore.DEFAULT_FILE);
        PluginManager manager = new PluginManager(
                Path.of(PluginFolderScanner.PLUGINS_DIR_NAME), hostVersion, stateStore);
        List<PluginListing> found = manager.listings();
        for (PluginListing item : found) {
            log.info(item.logLine());
        }
    }

    private static String readStartupProfile() {
        return readStartupProfile(Paths.get("config/configAccess.properties"), "gui-only");
    }

    static String readStartupProfile(Path configFile, String defaultProfile) {
        try {
            if (configFile != null && Files.exists(configFile)) {
                Properties props = new Properties();
                try (FileInputStream in = new FileInputStream(configFile.toFile())) {
                    props.load(in);
                }
                String profile = props.getProperty("startupProfile", defaultProfile);
                if (profile != null && !profile.isBlank()) {
                    return profile.trim();
                }
            }
        }
        catch (IOException e) {
            log.warn("Не удалось прочитать {}: {}", configFile, e.getMessage());
        }
        return defaultProfile;
    }

}



