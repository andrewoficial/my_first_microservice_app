package org.example.arch;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.lang.ArchRule;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Архитектурные правила направлений зависимостей (Фаза 3, «вишенка»).
 *
 * Слои: core (домен) -> services (сценарии) -> protocols (протоколы устройств)
 *       -> plugins (SPI + загрузчик) -> gui (Swing) / web (REST).
 *
 * Правила:
 *  - нижние слои НЕ зависят от верхних: core ничего не знает про gui/web/plugins;
 *  - НИКТО из ядра не зависит от gui — GUI сменяем (Swing -> Web), значит все
 *    зависимости направлены только В gui, никогда ИЗ gui;
 *  - в gui нет Spring-бизнес-бинов (@Service/@Component) — маркер бизнес-логики;
 *  - gui не дергает web-слой напрямую (вьюхи равноправны: Swing и Web);
 *  - protocols и plugins не знают про gui и web (кодек без окон и сокетов);
 *  - protocols МОЖЕТ реализовывать plugins.api (это и есть SPI-контракт),
 *    но не зависит от machinery загрузчика (PluginManager/ClassLoader и т.п.).
 *
 * Проверяются только пакеты org.example: чужие библиотеки (у которых свои пакеты
 * с сегментами web/gui) правилами не ловятся. Нарушение ломает mvn test.
 */
@AnalyzeClasses(packages = "org.example", importOptions = ImportOption.DoNotIncludeTests.class)
public class ArchitectureTest {

    private static final String CORE = "org.example.core";
    private static final String SERVICES = "org.example.services";
    private static final String PROTOCOLS = "org.example.protocols";
    private static final String PLUGINS = "org.example.plugins";
    private static final String PLUGINS_API = "org.example.plugins.api";
    private static final String GUI = "org.example.gui";
    private static final String WEB = "org.example.web";

    /** Загрузчик плагинов и его machinery — всё внутри plugins, кроме публичного api. */
    private static final DescribedPredicate<JavaClass> PLUGIN_LOADER =
            new DescribedPredicate<JavaClass>("reside in plugins loader (org.example.plugins, not plugins.api)") {
                @Override
                public boolean test(JavaClass javaClass) {
                    String p = javaClass.getPackageName();
                    return p.startsWith(PLUGINS) && !p.startsWith(PLUGINS_API);
                }
            };

    private static boolean inAny(JavaClass c, String... prefixes) {
        for (String prefix : prefixes) {
            if (c.getPackageName().startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /** Ядро-домен: только данные и формулы, никаких outward-зависимостей. */
    @ArchTest
    static final ArchRule coreIsPure = noClasses().that().resideInAPackage(CORE + "..")
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in gui, web, plugins, protocols or services") {
                @Override
                public boolean test(JavaClass c) {
                    return inAny(c, GUI, WEB, PLUGINS, PROTOCOLS, SERVICES);
                }
            });

    /** Сценарии не зависят от вьюх и загрузчика плагинов. */
    @ArchTest
    static final ArchRule servicesDoNotDependOnUi = noClasses().that().resideInAPackage(SERVICES + "..")
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in gui, web or plugins loader") {
                @Override
                public boolean test(JavaClass c) {
                    return c.getPackageName().startsWith(GUI)
                            || c.getPackageName().startsWith(WEB)
                            || PLUGIN_LOADER.test(c);
                }
            });

    /** Кодеки и сервисы протоколов: gui/web запрещены, из plugins разрешён только api. */
    @ArchTest
    static final ArchRule protocolsDoNotDependOnUi = noClasses().that().resideInAPackage(PROTOCOLS + "..")
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in gui, web or plugins loader") {
                @Override
                public boolean test(JavaClass c) {
                    return c.getPackageName().startsWith(GUI)
                            || c.getPackageName().startsWith(WEB)
                            || PLUGIN_LOADER.test(c);
                }
            });

    /** Загрузчик плагинов не зависит от вьюх (окна плагинов живут в gui/plugins). */
    @ArchTest
    static final ArchRule pluginLoaderDoNotDependOnUi = noClasses().that().resideInAPackage(PLUGINS + "..")
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in gui or web") {
                @Override
                public boolean test(JavaClass c) {
                    return c.getPackageName().startsWith(GUI)
                            || c.getPackageName().startsWith(WEB);
                }
            });

    /** Web-слой не зависит от Swing-вьюх. */
    @ArchTest
    static final ArchRule webDoNotDependOnGui = noClasses().that().resideInAPackage(WEB + "..")
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in gui") {
                @Override
                public boolean test(JavaClass c) {
                    return c.getPackageName().startsWith(GUI);
                }
            });

    /** В gui нет Spring-бизнес-бинов: логика живёт в сервисах и протоколах. */
    @ArchTest
    static final ArchRule noSpringBusinessBeansInGui = noClasses().that().resideInAPackage(GUI + "..")
            .should().beAnnotatedWith(Service.class)
            .orShould().beAnnotatedWith(Component.class);

    /**
     * Настройки приложения оба UI читают только через SettingsService:
     * ни окно настроек Swing, ни web-контроллеры не трогают MyProperties
     * напрямую (иначе веб-дубль обрастает собственными бизнес-правилами).
     */
    @ArchTest
    static final ArchRule settingsViewsGoThroughSettingsService = noClasses().that()
            .resideInAnyPackage("org.example.gui.settings..", WEB)
            .should().dependOnClassesThat(new DescribedPredicate<JavaClass>(
                    "reside in services.properties") {
                @Override
                public boolean test(JavaClass c) {
                    return c.getPackageName().startsWith("org.example.services.properties");
                }
            });
}
