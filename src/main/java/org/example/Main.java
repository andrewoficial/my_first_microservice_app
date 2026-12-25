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
import org.example.bootstrap.CompositionRoot;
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
    private static CompositionRoot appRoot;
    private static MainWindow mainWindow = null;
    public static void main(String[] args) {
        System.setProperty("java.awt.headless", "false"); // Устанавливаем GUI-режим
        // Skip Spring's BackgroundPreinitializer (e.g. Hibernate Validator warmup) on startup.
        // gui-only excludes ValidationAutoConfiguration, but preinit still touches the classpath.
        System.setProperty("spring.backgroundpreinitializer.ignore", "true");

        String startupProfile = readStartupProfile();
        log.info("Профиль запуска: {}", startupProfile);
        log.info("Component scan: org.example.services, transport, web (+ Import: MainLeftPanelStateCollection)");

        // Ранняя регистрация внешних протоколов (YAML/jar): должна случиться ДО
        // загрузки настроек — иначе MyProperties отбрасывает сохранённый протокол
        // (например 'FVD1-YAML') как неизвестный, и выбор вкладки сбрасывается.
        logPlugins(readAppVersion());

        // gui-only excludes (JPA/Hikari/Security/Web) are applied by GuiOnlyEnvironmentPostProcessor
        // — Spring Boot 4 package names + early Environment hook. Do not use Boot 2/3 class names
        // or builder.properties(String...) without "key=value" form; both silently fail.
        context = new SpringApplicationBuilder(Main.class)
                .profiles(startupProfile)
                .run(args);

        CompositionRoot startupRoot = CompositionRoot.from(context);
        appRoot = startupRoot;
        logPlugins(startupRoot.properties().getVersion());
        ThemeManager.apply(AppTheme.fromKey(startupRoot.properties().getGuiTheme()));
        SwingUtilities.invokeLater(() -> mainWindow = new MainWindow(
                startupRoot.properties(),
                startupRoot.settingsService(),
                startupRoot.anyPoolService(),
                startupRoot.leftPanelStateCollection(),
                startupRoot.connectionSettingsService(),
                startupRoot.serialLifecycleService(),
                startupRoot.bleLifecycleService(),
                startupRoot.bleTerminalService(),
                startupRoot.hidLifecycleService(),
                startupRoot.hidMonitorService(),
                startupRoot.commandCatalogService(),
                startupRoot.tabRedirectService(),
                startupRoot.webSocketLifecycleService(),
                startupRoot.vegaConsoleService(),
                startupRoot.customRulesService(),
                startupRoot.acu10fdService(),
                startupRoot.pollingService(),
                startupRoot.tabService(),
                startupRoot.answerStorage(),
                startupRoot.graphDataRepository(),
                startupRoot.updateCheckService(),
                startupRoot.launcherUpdateCheckService(),
                startupRoot
        ));
    }

    public static void restart(String newProfile) {
        String savedPort = (mainWindow != null && context != null && context.isActive() && appRoot != null)
                ? appRoot.properties().getPrt() : "8080";

        context = RestartCoordinator.restart(context, Main.class, newProfile, savedPort);
        CompositionRoot restartedRoot = CompositionRoot.from(context);
        appRoot = restartedRoot;
        logPlugins(restartedRoot.properties().getVersion());

        if (mainWindow != null) {
            SwingUtilities.invokeLater(() -> mainWindow.updateServices(
                    restartedRoot.properties(),
                    restartedRoot.settingsService(),
                    restartedRoot.anyPoolService(),
                    restartedRoot.leftPanelStateCollection(),
                    restartedRoot.answerStorage(),
                    restartedRoot.graphDataRepository(),
                    restartedRoot.serialLifecycleService(),
                    restartedRoot.bleLifecycleService(),
                    restartedRoot.bleTerminalService(),
                    restartedRoot.hidLifecycleService(),
                    restartedRoot.hidMonitorService(),
                    restartedRoot.commandCatalogService(),
                    restartedRoot.tabRedirectService(),
                    restartedRoot.webSocketLifecycleService(),
                    restartedRoot.vegaConsoleService(),
                    restartedRoot.customRulesService(),
                    restartedRoot.acu10fdService(),
                    restartedRoot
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

        // YAML-протоколы: plugins/*.yaml становятся протоколами с суффиксом -YAML
        org.example.protocols.manifest.YamlProtocolRegistry.scan(
                Path.of(org.example.plugins.PluginFolderScanner.PLUGINS_DIR_NAME));
        for (String yamlId : org.example.protocols.manifest.YamlProtocolRegistry.supported()) {
            boolean okProtocol = org.example.protocols.BuiltInProtocolFactory
                    .registerExternal(yamlId,
                            port -> org.example.protocols.manifest.YamlProtocolRegistry
                                    .createDevice(yamlId, port));
            boolean okCatalog = org.example.protocols.BuiltInCatalogFactory
                    .registerExternal(yamlId,
                            org.example.protocols.manifest.YamlProtocolRegistry.catalog(yamlId));
            if (okProtocol && okCatalog) {
                log.info("YAML-протокол зарегистрирован: {}", yamlId);
            }
        }
        for (String warning : org.example.protocols.manifest.YamlProtocolRegistry.warnings()) {
            log.warn("YAML-плагины: {}", warning);
        }

        // jar-плагины: каталог из карточки регистрируется с суффиксом -JAR
        try (org.example.plugins.PluginLoadResult jarResult =
                     new org.example.plugins.PluginLoader(hostVersion)
                             .load(Path.of(org.example.plugins.PluginFolderScanner.PLUGINS_DIR_NAME))) {
            for (org.example.plugins.LoadedPlugin plugin : jarResult.plugins()) {
                String jarId = plugin.card().id() + "-JAR";
                boolean okCatalog = org.example.protocols.BuiltInCatalogFactory
                        .registerExternal(jarId, plugin.catalog());
                boolean okProtocol = org.example.protocols.BuiltInProtocolFactory
                        .registerExternal(jarId, port -> catalogDevice(port, plugin.catalog()));
                if (okCatalog && okProtocol) {
                    log.info("jar-плагин зарегистрирован как протокол: {}", jarId);
                }
            }
            for (org.example.plugins.PluginListing item : jarResult.skipped()) {
                log.warn("jar-плагин пропущен: {}", item.logLine());
            }
        }
    }

    /** Версия приложения до старта Spring: из отфильтрованного application.properties. */
    private static String readAppVersion() {
        try (var in = Main.class.getResourceAsStream("/application.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String version = props.getProperty("app.version");
                if (version != null && !version.isBlank() && !version.contains("@")) {
                    return version.trim();
                }
            }
        }
        catch (IOException e) {
            log.warn("Не удалось прочитать app.version: {}", e.getMessage());
        }
        return "2.0.3";
    }

    private static org.example.protocols.device.SomeDevice catalogDevice(
            com.fazecast.jSerialComm.SerialPort port, org.example.plugins.api.DeviceCatalog catalog) {
        return new org.example.protocols.manifest.CatalogDevice(
                port, catalog, org.example.transport.serial.StringEndianList.CR_LF);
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



