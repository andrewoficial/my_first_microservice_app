package parsers.com.ecttc290;

import org.example.device.protEctTc290.EctTc290CommandRegistry;
import org.example.device.command.SingleCommand;
import org.example.services.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Тесты реестра ECT TC290 (монитор температуры, ASCII-протокол с '@'-адресацией).
 * Direct-команды (CRDG? N) возвращают 1 значение, broadcast (CRDG?) — 10 значений
 * через запятую. Минимальные длины ответов: 7/27/37 (direct), 85/170/200 (broadcast).
 *
 * ВАЖНО (текущее поведение): direct-команды зарегистрированы с хвостовым пробелом
 * ("CRDG? "), но getCommand ищет через TrimNormalizer и возвращает broadcast-команду —
 * direct-парсеры недостижимы через getCommand. В тестах они берутся из commandPool
 * по точному ключу (см. TODO.md, баг №5).
 */
public class EctTc290CommandRegistryTest {

    private EctTc290CommandRegistry registry;

    @BeforeEach
    public void setUp() {
        registry = new EctTc290CommandRegistry();
    }

    @SuppressWarnings("unchecked")
    private SingleCommand direct(String nameWithSpace) throws Exception {
        Field f = registry.getCommandList().getClass().getDeclaredField("commandPool");
        f.setAccessible(true);
        return ((Map<String, SingleCommand>) f.get(registry.getCommandList())).get(nameWithSpace);
    }

    // ------------------------------------------------------------------
    // Реестр: direct-команды с хвостовым пробелом, broadcast — без
    // ------------------------------------------------------------------

    @Test
    @DisplayName("Реестр содержит 3 direct (с пробелом) и 3 broadcast команды")
    public void registryContainsCommands() throws Exception {
        assertTrue(registry.getCommandList().isKnownCommand("CRDG?"));
        assertTrue(registry.getCommandList().isKnownCommand("KRDG?"));
        assertTrue(registry.getCommandList().isKnownCommand("SRDG?"));
        assertFalse(registry.getCommandList().isKnownCommand("MRDG?"));
        assertNotNull(direct("CRDG? "));
        assertNotNull(direct("KRDG? "));
        assertNotNull(direct("SRDG? "));
        // НАЙДЕН БАГ (2026-11-30): getCommand("CRDG? ") нормализуется TrimNormalizer'ом
        // и возвращает broadcast-команду — direct-парсеры через getCommand недостижимы
        assertSame(registry.getCommandList().getCommand("CRDG?"),
                registry.getCommandList().getCommand("CRDG? "));
    }

    // ------------------------------------------------------------------
    // Direct: одно значение
    // ------------------------------------------------------------------

    @Test
    @DisplayName("CRDG? N: валидный ответ — температура в °C")
    public void crdgDirectValid() throws Exception {
        AnswerValues av = direct("CRDG? ").parse("29.1899".getBytes());

        assertNotNull(av);
        assertEquals(29.1899, av.getValues()[0]);
        assertEquals(" °C", av.getUnits()[0]);
    }

    @Test
    @DisplayName("CRDG? N: мусор вокруг числа вырезается регуляркой")
    public void crdgDirectStripsJunk() throws Exception {
        AnswerValues av = direct("CRDG? ").parse("abc -12.5 xyz".getBytes());

        assertNotNull(av);
        assertEquals(-12.5, av.getValues()[0]);
    }

    @Test
    @DisplayName("CRDG? N: короче 7 байт — null")
    public void crdgDirectTooShort() throws Exception {
        assertNull(direct("CRDG? ").parse("29.18".getBytes()));
    }

    @Test
    @DisplayName("CRDG? N: не число (без цифр) — null")
    public void crdgDirectNotANumber() throws Exception {
        assertNull(direct("CRDG? ").parse("abcdef".getBytes()));
    }

    @Test
    @DisplayName("KRDG? N: ответ короче 27 байт — null; валидный — °K")
    public void krdgDirect() throws Exception {
        assertNull(direct("KRDG? ").parse("356.299".getBytes()));

        String padded = "0".repeat(20) + "356.299" + "0".repeat(5);
        AnswerValues av = direct("KRDG? ").parse(padded.getBytes());
        assertNotNull(av);
        assertEquals(356.299, av.getValues()[0]);
        assertEquals(" °K", av.getUnits()[0]);
    }

    @Test
    @DisplayName("SRDG? N: ответ короче 27 байт — null; валидный парсится KRDG-парсером ( °K, текущее поведение)")
    public void srdgDirect() throws Exception {
        assertNull(direct("SRDG? ").parse("123.45".getBytes()));

        String padded = "0".repeat(30) + "123.45" + "0".repeat(5);
        AnswerValues av = direct("SRDG? ").parse(padded.getBytes());
        assertNotNull(av);
        assertEquals(123.45, av.getValues()[0]);
        // createSrdgDirect использует this::parseKrdgDirect — единицы « °K», а не « Units»
        assertEquals(" °K", av.getUnits()[0]);
    }

    // ------------------------------------------------------------------
    // Broadcast: 10 значений через запятую
    // ------------------------------------------------------------------

    @Test
    @DisplayName("CRDG?: 10 значений в °C (пример из документации)")
    public void crdgBroadcastValid() {
        String response = "0.000000,0.000000,21.736603,0.000000,0.000000,0.000000,0.000000,0.000000,0.000000,0.000000";

        AnswerValues av = registry.getCommandList().getCommand("CRDG?").parse(response.getBytes());

        assertNotNull(av);
        assertEquals(10, av.getCounter());
        assertEquals(21.736603, av.getValues()[2]);
        assertEquals(0.0, av.getValues()[0]);
        assertEquals(" °C", av.getUnits()[0]);
        assertEquals(" °C", av.getUnits()[9]);
    }

    @Test
    @DisplayName("KRDG?: 10 значений в °K, ответ короче 170 — null")
    public void krdgBroadcast() {
        assertNull(registry.getCommandList().getCommand("KRDG?")
                .parse("1.0,2.0,3.0,4.0,5.0,6.0,7.0,8.0,9.0,10.0".getBytes()));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format("%017.7f", 300.0 + i));
        }
        AnswerValues av = registry.getCommandList().getCommand("KRDG?").parse(sb.toString().getBytes());
        assertNotNull(av);
        assertEquals(10, av.getCounter());
        assertEquals(300.0, av.getValues()[0]);
        assertEquals(" °K", av.getUnits()[0]);
    }

    @Test
    @DisplayName("SRDG?: 10 значений Units, ответ короче 200 — null")
    public void srdgBroadcast() {
        assertNull(registry.getCommandList().getCommand("SRDG?")
                .parse("1.0,2.0,3.0,4.0,5.0,6.0,7.0,8.0,9.0,10.0".getBytes()));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i > 0) sb.append(',');
            sb.append(String.format("%020.9f", 1.5 + i));
        }
        AnswerValues av = registry.getCommandList().getCommand("SRDG?").parse(sb.toString().getBytes());
        assertNotNull(av);
        assertEquals(10, av.getCounter());
        assertEquals(" Units", av.getUnits()[0]);
    }

    @Test
    @DisplayName("CRDG?: битое поле ПОСЛЕДНИМ — весь ответ null; В СЕРЕДИНЕ — NPE (найден баг)")
    public void crdgBroadcastBadField() {
        // Баг (2026-11-30): после битого поля answerValues = null, но цикл продолжается
        // и следующий addValue кидает NullPointerException
        StringBuilder midGarbage = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i > 0) midGarbage.append(',');
            midGarbage.append(i == 5 ? "garbage" : String.format("%012.6f", (double) i));
        }
        assertTrue(midGarbage.length() >= 85);
        assertThrows(NullPointerException.class,
                () -> registry.getCommandList().getCommand("CRDG?").parse(midGarbage.toString().getBytes()));

        // Хвостовое битое поле — просто null (без NPE)
        StringBuilder tailGarbage = new StringBuilder();
        for (int i = 0; i < 10; i++) {
            if (i > 0) tailGarbage.append(',');
            tailGarbage.append(i == 9 ? "garbage" : String.format("%012.6f", (double) i));
        }
        assertNull(registry.getCommandList().getCommand("CRDG?").parse(tailGarbage.toString().getBytes()));
    }

    @Test
    @DisplayName("CRDG?: ответ короче 85 байт — null")
    public void crdgBroadcastTooShort() {
        assertNull(registry.getCommandList().getCommand("CRDG?")
                .parse("1.0,2.0,3.0".getBytes()));
    }

    // ------------------------------------------------------------------
    // Адресные префиксы приборов (ECT шлёт '@01CRDG?' / '001CRDG?')
    // ------------------------------------------------------------------

    @Test
    @DisplayName("getCommand: '001CRDG?' и '@01CRDG?' находят broadcast CRDG?")
    public void addressPrefixResolvesToBroadcast() {
        assertSame(registry.getCommandList().getCommand("CRDG?"),
                registry.getCommandList().getCommand("001CRDG?"));
        assertSame(registry.getCommandList().getCommand("CRDG?"),
                registry.getCommandList().getCommand("@01CRDG?"));
    }

    @Test
    @DisplayName("getCommand: '@01CRDG? 1' находит DIRECT CRDG? через PrefixCutNormalizer (важно!)")
    public void addressPrefixWithArgumentNotFound() throws Exception {
        // Цепочка нормализаторов: "@01CRDG? 1" -> отрезаем адрес -> "CRDG? 1" ->
        // PrefixCutNormalizer режет до 6 символов -> "CRDG? " — и это КЛЮЧ direct-команды!
        // Именно так приложение достаёт direct-парсер, хотя getCommand("CRDG? ")
        // (без адреса) возвращает broadcast (см. баг №5 в TODO)
        assertSame(direct("CRDG? "),
                registry.getCommandList().getCommand("@01CRDG? 1"));
        assertSame(direct("KRDG? "),
                registry.getCommandList().getCommand("@01KRDG? 1"));
    }

    @Test
    @DisplayName("KRDG?/SRDG? direct: мусор вокруг числа вырезается, не-число — null")
    public void krdgSrdgDirectJunkAndGarbage() throws Exception {
        AnswerValues krdg = direct("KRDG? ")
                .parse(("xyz" + "0".repeat(15) + "356.299" + "abc").getBytes());
        assertNotNull(krdg);
        assertEquals(356.299, krdg.getValues()[0]);

        String srdgFrame = "-" + "0".repeat(25) + "123.45" + "0".repeat(5);
        assertTrue(srdgFrame.length() >= 37);
        AnswerValues srdg = direct("SRDG? ").parse(srdgFrame.getBytes());
        assertNotNull(srdg);
        assertEquals(-123.45, srdg.getValues()[0]);

        assertNull(direct("KRDG? ").parse(new String(new char[30]).replace('\0', 'a').getBytes()));
    }
}
