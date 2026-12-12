package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.util.Properties;

import org.example.core.utilites.DeviceNameShortener;
import org.example.services.pooling.answers.AnswerStorage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Тесты v2-настройки tabNameLimit (лимит имени прибора при выводе во вкладку):
 * значение по умолчанию 8, запись через settingsLoader (v2: key = HEX + preview),
 * сеттер зажимает значение в 6..64.
 * MyProperties создаётся как CALLS_REAL_METHODS-мок — файлов не касается.
 */
public class MyPropertiesTabNameLimitTest {
    private static final int N_10 = 10;
    private static final int N_100 = 100;
    private static final int N_12 = 12;
    private static final int N_3 = 3;
    private static final int N_6 = 6;
    private static final int N_64 = 64;
    private static final int N_8 = 8;

    private MyPropertiesFileHandler fileHandler;
    private MyProperties myProperties;
    private Properties properties;

    @BeforeEach
    public void setUp() throws Exception {
        properties = new Properties();
        fileHandler = mock(MyPropertiesFileHandler.class);
        when(fileHandler.getSettingFile()).thenReturn(new File("tabNameLimit-test.properties"));
        when(fileHandler.loadPropertiesFromFile()).thenReturn(properties);

        myProperties = mock(MyProperties.class, Mockito.withSettings()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
        setField(myProperties, "fileHandler", fileHandler);
        setField(myProperties, "properties", properties);
        setField(myProperties, "settingsLoader", new MyPropertiesSettingsLoader(fileHandler, properties));
        setField(myProperties, "tabNameLimit", DeviceNameShortener.DEFAULT_TAB_NAME_LIMIT);
    }

    @AfterEach
    public void tearDown() {
        Mockito.reset(myProperties);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                java.lang.reflect.Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            }
            catch (NoSuchFieldException e) {
                c = c.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }

    @Test
    @DisplayName("Значение по умолчанию — 8")
    public void defaultValueIs8() {
        assertEquals(N_8, myProperties.getTabNameLimit());
    }

    @Test
    @DisplayName("Сеттер сохраняет значение в v2-настройки и в поле")
    public void setterStoresValue() {
        myProperties.setTabNameLimit(N_12);

        assertEquals(N_12, myProperties.getTabNameLimit());
        assertEquals("12", properties.getProperty("tabNameLimit"));
    }

    @Test
    @DisplayName("Сеттер зажимает значение в 6..64 (3 -> 6, 100 -> 64)")
    public void setterClamps() {
        myProperties.setTabNameLimit(N_3);
        assertEquals(N_6, myProperties.getTabNameLimit());

        myProperties.setTabNameLimit(N_100);
        assertEquals(N_64, myProperties.getTabNameLimit());
        assertEquals("64", properties.getProperty("tabNameLimit"));
    }

    @Test
    @DisplayName("Чтение из properties: загруженное значение применяется")
    public void loadedFromProperties() throws Exception {
        properties.setProperty("tabNameLimit", "10");

        myProperties = mock(MyProperties.class, Mockito.withSettings()
                .defaultAnswer(Mockito.CALLS_REAL_METHODS));
        setField(myProperties, "fileHandler", fileHandler);
        setField(myProperties, "properties", properties);
        setField(myProperties, "settingsLoader", new MyPropertiesSettingsLoader(fileHandler, properties));
        // initializeProperties читает пары идентификаторов в AnswerStorage и коллекцию вкладок
        setField(myProperties, "answerStorage",
                org.mockito.Mockito.mock(AnswerStorage.class));
        setField(myProperties, "leftPanelStateCollection",
                org.example.core.MainLeftPanelStateCollection.getInstance());

        java.lang.reflect.Method init = MyProperties.class.getDeclaredMethod("initializeProperties");
        init.setAccessible(true);
        init.invoke(myProperties);

        assertEquals(N_10, myProperties.getTabNameLimit());
        assertTrue(properties.containsKey("tabNameLimit"));

        // initializeProperties через processParameters регистрирует вкладку в глобальном синглтоне
        org.example.core.MainLeftPanelStateCollection.getInstance().clearCollection();
    }
}
