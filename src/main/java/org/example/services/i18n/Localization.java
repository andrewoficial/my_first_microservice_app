package org.example.services.i18n;

import java.text.MessageFormat;
import java.util.Locale;
import java.util.MissingResourceException;
import java.util.ResourceBundle;

import org.example.services.properties.MyProperties;

/**
 * Простой сервис локализации Swing-интерфейса.
 *
 * <p>Поддерживаются русский и английский языки. Выбранный язык хранится в
 * {@link MyProperties} ({@code guiLanguage}) и переживает перезапуск приложения.
 * Если настройки ещё не инициализированы, язык определяется по системной локали.</p>
 *
 * <p>Ключи лежат в {@code i18n/messages_ru.properties} и
 * {@code i18n/messages_en.properties}. Для неизвестного языка используется
 * английский вариант.</p>
 */
public final class Localization {

    private static final String BUNDLE = "i18n.messages";
    private static final Localization INSTANCE = new Localization();

    /** Настройки программы; привязываются из точки композиции после старта Spring. */
    private static volatile MyProperties properties;

    private volatile Language language;
    private volatile ResourceBundle bundle;

    private Localization() {
        language = detectLanguage();
        ResourceBundle loaded;
        try {
            loaded = load(language);
        }
        catch (MissingResourceException e) {
            // Бандлы локализации отсутствуют — интерфейс работает с ключами как есть.
            loaded = null;
        }
        bundle = loaded;
    }

    public static Localization get() {
        return INSTANCE;
    }

    /**
     * Привязывает настройки программы. Вызывается один раз при старте
     * из {@code CompositionRoot.activateStatics()}; до привязки язык
     * определяется по системной локали.
     */
    public static void bind(MyProperties props) {
        properties = props;
        try {
            INSTANCE.language = INSTANCE.detectLanguage();
            INSTANCE.bundle = INSTANCE.load(INSTANCE.language);
        }
        catch (MissingResourceException e) {
            // Бандлы локализации отсутствуют — остаются язык по умолчанию и пустой бандл.
        }
    }

    /** Языки, которые пока поддерживает интерфейс. */
    public enum Language {
        RU("ru", "Русский"),
        EN("en", "English");

        private final String code;
        private final String displayName;

        Language(String code, String displayName) {
            this.code = code;
            this.displayName = displayName;
        }

        public String getCode() {
            return code;
        }

        public Locale getLocale() {
            return Locale.forLanguageTag(code);
        }

        /** По коду из настроек; неизвестный код трактуется как русский. */
        public static Language fromCode(String code) {
            if (code != null && code.toLowerCase(Locale.ROOT).startsWith("en")) {
                return EN;
            }
            return RU;
        }

        @Override
        public String toString() {
            return displayName;
        }
    }

    public Language getLanguage() {
        return language;
    }

    /**
     * Переключает язык и сохраняет выбор в настройках.
     */
    public void setLanguage(Language newLanguage) {
        Language target = newLanguage == null ? Language.RU : newLanguage;
        if (target == language) {
            return;
        }
        language = target;
        bundle = load(target);
        if (properties != null) {
            properties.setGuiLanguage(target.getCode());
        }
    }

    /**
     * Строка по ключу. Для форматирования можно передавать аргументы в стиле
     * {@link MessageFormat}: {@code tr("key", value)}.
     */
    public String tr(String key, Object... args) {
        if (key == null || key.isBlank()) {
            return "";
        }
        String pattern;
        try {
            pattern = bundle.getString(key);
        }
        catch (MissingResourceException e) {
            return key;
        }
        return args == null || args.length == 0
                ? pattern
                : MessageFormat.format(pattern, args);
    }

    private Language detectLanguage() {
        if (properties != null) {
            String saved = properties.getGuiLanguage();
            if (saved != null && !saved.isBlank()) {
                return Language.fromCode(saved);
            }
        }
        return Language.fromCode(Locale.getDefault().getLanguage());
    }

    private static ResourceBundle load(Language target) {
        return ResourceBundle.getBundle(BUNDLE, target.getLocale());
    }
}
