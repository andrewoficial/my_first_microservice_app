package org.example.services.properties;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.io.File;
import java.lang.reflect.Field;
import java.util.Properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Регрессия для бага: чекбокс оффлайн/онлайн не запоминался, потому что
 * setDrv/setUrl/setUsr/setPwd меняли только поля в памяти. Эти сеттеры должны
 * обновлять Properties и писать файл через MyPropertiesFileHandler.
 */
class MyPropertiesServerSettingsPersistenceTest {

    /** Число сеттеров серверных настроек, каждое сохранение вызывает updateFileFromProperties. */
    private static final int EXPECTED_PERSIST_CALLS = 5;

    private MyPropertiesFileHandler fileHandler;
    private Properties properties;
    private MyProperties myProperties;

    @BeforeEach
    void setUp() throws Exception {
        fileHandler = mock(MyPropertiesFileHandler.class);
        when(fileHandler.getSettingFile()).thenReturn(new File("configAccess-test.properties"));
        properties = new Properties();

        myProperties = mock(MyProperties.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        setField(myProperties, "fileHandler", fileHandler);
        setField(myProperties, "properties", properties);
        setField(myProperties, "settingsLoader", new MyPropertiesSettingsLoader(fileHandler, properties));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Class<?> c = target.getClass();
        while (c != null) {
            try {
                Field f = c.getDeclaredField(name);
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
    @DisplayName("setDrv/setUrl/setUsr/setPwd/setPrt сохраняют значения в properties и файл")
    void serverSettingsSettersPersistValues() {
        myProperties.setDrv("org.postgresql.Driver");
        myProperties.setUrl("jdbc:postgresql://localhost:5432/elephant");
        myProperties.setUsr("user");
        myProperties.setPwd("secret");
        myProperties.setPrt("9090");

        assertEquals("org.postgresql.Driver", myProperties.getDrv());
        assertEquals("jdbc:postgresql://localhost:5432/elephant", myProperties.getUrl());
        assertEquals("user", myProperties.getUsr());
        assertEquals("secret", myProperties.getPwd());
        assertEquals("9090", myProperties.getPrt());

        assertEquals("org.postgresql.Driver", properties.getProperty("drv"));
        assertEquals("jdbc:postgresql://localhost:5432/elephant", properties.getProperty("url"));
        assertEquals("user", properties.getProperty("usr"));
        assertEquals("secret", properties.getProperty("pwd"));
        assertEquals("9090", properties.getProperty("prt"));

        // each setter persists through file handler
        verify(fileHandler, org.mockito.Mockito.atLeast(EXPECTED_PERSIST_CALLS))
                .updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setUsr/setPwd допускают пустую строку (H2/offline режим)")
    void emptyUserAndPasswordArePersisted() {
        myProperties.setUsr("");
        myProperties.setPwd("");

        assertEquals("", myProperties.getUsr());
        assertEquals("", myProperties.getPwd());
        assertEquals("", properties.getProperty("usr"));
        assertEquals("", properties.getProperty("pwd"));
        verify(fileHandler, org.mockito.Mockito.atLeast(2)).updateFileFromProperties(properties);
    }
}
