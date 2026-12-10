package org.example.services.properties;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Characterization-тесты загрузчика настроек. Файловый handler всегда мок:
 * реальные config/*.properties не читаются и не перезаписываются.
 */
class MyPropertiesSettingsLoaderAdditionalTest {
    private MyPropertiesFileHandler fileHandler;
    private Properties properties;
    private MyPropertiesSettingsLoader loader;

    @BeforeEach
    void setUp() {
        fileHandler = mock(MyPropertiesFileHandler.class);
        properties = new Properties();
        loader = new MyPropertiesSettingsLoader(fileHandler, properties);
    }

    @Test
    @DisplayName("getBoolean: null-имя и существующее значение; отсутствие/нулевое значение пишут default")
    void getBoolean() {
        assertTrue(loader.getBoolean(null, true));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        properties.setProperty("flag", "TRUE");
        assertTrue(loader.getBoolean("flag", false));
        properties.setProperty("flag", "anything");
        assertFalse(loader.getBoolean("flag", true));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        assertTrue(loader.getBoolean("newFlag", true));
        assertEquals("true", properties.getProperty("newFlag"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);

        properties.put("nullFlag", new Object());
        assertFalse(loader.getBoolean("nullFlag", false));
        assertEquals("false", properties.getProperty("nullFlag"));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getInt: разбор числа, null-имя, добавление и восстановление повреждённого значения")
    void getInt() {
        assertEquals(7, loader.getInt(null, 7));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        properties.setProperty("port", "8080");
        assertEquals(8080, loader.getInt("port", 1));

        assertEquals(42, loader.getInt("missing", 42));
        assertEquals("42", properties.getProperty("missing"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);

        // Hashtable не хранит null: не-String значение даёт containsKey=true и getProperty=null
        properties.put("nulled", new Object());
        assertEquals(5, loader.getInt("nulled", 5));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);

        properties.setProperty("bad", "abc");
        assertEquals(9, loader.getInt("bad", 9));
        assertEquals("9", properties.getProperty("bad"));
        verify(fileHandler, times(3)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getDouble: parsing, null-имя, добавление и восстановление повреждённого значения")
    void getDouble() {
        assertEquals(1.5, loader.getDouble(null, 1.5));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        properties.setProperty("scale", "12.5");
        assertEquals(12.5, loader.getDouble("scale", 0.0));

        assertEquals(2.25, loader.getDouble("missing", 2.25));
        assertEquals("2.25", properties.getProperty("missing"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);

        // Hashtable не хранит null: не-String значение даёт containsKey=true и getProperty=null
        properties.put("nulled", new Object());
        assertEquals(3.5, loader.getDouble("nulled", 3.5));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);

        properties.setProperty("bad", "abc");
        assertEquals(4.5, loader.getDouble("bad", 4.5));
        assertEquals("4.5", properties.getProperty("bad"));
        verify(fileHandler, times(3)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getString: null-имя/null-default дают пустую строку; пустое значение заменяется")
    void getString() {
        assertEquals("", loader.getString(null, "fallback"));
        assertEquals("", loader.getString("name", null));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        properties.setProperty("name", "value");
        assertEquals("value", loader.getString("name", "fallback"));

        assertEquals("new", loader.getString("absent", "new"));
        assertEquals("new", properties.getProperty("absent"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);

        // Hashtable не хранит null: не-String значение даёт containsKey=true и getProperty=null
        properties.put("nulled", new Object());
        assertEquals("d", loader.getString("nulled", "d"));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);

        properties.setProperty("empty", "");
        assertEquals("d2", loader.getString("empty", "d2"));
        assertEquals("d2", properties.getProperty("empty"));
        verify(fileHandler, times(3)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getStringArray: защита от minSize<0/null-имени, default-массив и split по ', '")
    void getStringArray() {
        assertNull(loader.getStringArray("a", "x", -1));
        assertNull(loader.getStringArray(null, "x", 1));
        verify(fileHandler, never()).updateFileFromProperties(properties);

        assertArrayEquals(new String[]{"d", "d", "d"}, loader.getStringArray("arr", "d", 3));
        assertEquals("d, d, d", properties.getProperty("arr"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);

        properties.setProperty("arr", "a, b,c");
        assertArrayEquals(new String[]{"a", "b,c"}, loader.getStringArray("arr", "d", 1));

        assertArrayEquals(new String[]{"", ""}, loader.getStringArray("nullDefault", null, 2));
        assertEquals(", ", properties.getProperty("nullDefault"));

        // Hashtable не хранит null: не-String значение даёт containsKey=true и getProperty=null
        properties.put("nulled", new Object());
        assertThrows(NullPointerException.class, () -> loader.getStringArray("nulled", "x", 1));
    }

    @Test
    @DisplayName("getStringArray: короткое значение дополняется default до minSize без записи в файл")
    void getStringArrayPadsLiteralToMinSize() {
        properties.setProperty("arr", "a");

        assertArrayEquals(new String[]{"a", "", ""}, loader.getStringArray("arr", "", 3));
        verify(fileHandler, never()).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getStringArray: короткий v2-массив дополняется default до minSize")
    void getStringArrayPadsStoredToMinSize() {
        when(fileHandler.loadArray("arr")).thenReturn(Optional.of(List.of("x")));

        assertArrayEquals(new String[]{"x", "d"}, loader.getStringArray("arr", "d", 2));
    }

    @Test
    @DisplayName("getIntegerArray: отрицательный minSize и null-имя → IllegalArgumentException")
    void getIntegerArrayInvalidArguments() {
        assertThrows(IllegalArgumentException.class, () -> loader.getIntegerArray("a", 1, -1));
        assertThrows(IllegalArgumentException.class, () -> loader.getIntegerArray(null, 1, 1));
        verify(fileHandler, never()).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getIntegerArray: создание default-массива пишет файл дважды; null-default превращается в 0")
    void getIntegerArrayCreatesDefaults() {
        assertArrayEquals(new Integer[]{7, 7}, loader.getIntegerArray("ints", 7, 2));
        assertEquals("7, 7", properties.getProperty("ints"));
        // createDefaultArray сохраняет массив, затем saveIntegerArray сохраняет его ещё раз
        verify(fileHandler, times(2)).updateFileFromProperties(properties);

        assertArrayEquals(new Integer[]{0, 0}, loader.getIntegerArray("other", null, 2));
        assertEquals("0, 0", properties.getProperty("other"));
        verify(fileHandler, times(4)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getIntegerArray: мусорные элементы заменяются default и сохраняются")
    void getIntegerArrayReplacesBadElements() {
        properties.setProperty("ints", "1, bad, 3");

        assertArrayEquals(new Integer[]{1, 8, 3}, loader.getIntegerArray("ints", 8, 1));
        assertEquals("1, 8, 3", properties.getProperty("ints"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("getIntegerArray: короткий массив дополняется до minSize и сохраняется")
    void getIntegerArrayPadsToMinSize() {
        properties.setProperty("ints", "1");

        assertArrayEquals(new Integer[]{1, 4, 4}, loader.getIntegerArray("ints", 4, 3));
        assertEquals("1, 4, 4", properties.getProperty("ints"));
        verify(fileHandler, times(1)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setString/setBoolean/setInt/saveIntegerArray: валидные значения пишутся; пустые — игнорируются")
    void setters() {
        loader.setString("", "x");
        loader.setString("name", null);
        loader.setString("name", "");
        verify(fileHandler, never()).updateFileFromProperties(properties);

        loader.setString("name", "value");
        assertEquals("value", properties.getProperty("name"));
        loader.setString("name", "new");
        assertEquals("new", properties.getProperty("name"));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);

        loader.setBoolean("flag", true);
        assertEquals("true", properties.getProperty("flag"));
        loader.setBoolean("flag", false);
        assertEquals("false", properties.getProperty("flag"));

        loader.setInt("port", 8080);
        assertEquals("8080", properties.getProperty("port"));

        loader.saveIntegerArray("ids", new Integer[]{1, 2, 3});
        assertEquals("1, 2, 3", properties.getProperty("ids"));
        verify(fileHandler, times(6)).updateFileFromProperties(properties);
    }

    @Test
    @DisplayName("setStringArray: null-элементы либо заменяются пустыми, либо становятся 'null'")
    void setStringArray() {
        String[] withNulls = {"a", null, "b"};

        loader.setStringArray("arr", withNulls, true);
        assertEquals("a, , b", properties.getProperty("arr"));
        assertArrayEquals(new String[]{"a", null, "b"}, withNulls, "исходный массив не меняется");

        loader.setStringArray("arr", withNulls, false);
        assertEquals("a, null, b", properties.getProperty("arr"));
        assertThrows(NullPointerException.class, () -> loader.setStringArray("bad", null, true));
        verify(fileHandler, times(2)).updateFileFromProperties(properties);
    }
}
