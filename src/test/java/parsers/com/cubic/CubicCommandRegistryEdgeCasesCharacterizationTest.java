package parsers.com.cubic;

import org.example.protocols.cubic.CubicCommandRegistry;
import org.example.protocols.command.SingleCommand;
import org.example.services.pooling.answers.AnswerValues;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Characterization непокрытых краёв CubicCommandRegistry. Старые тесты оставляем в покое:
 * здесь только «добираем» lambda-сборщики, короткие ответы и ветки парсеров версии/серии.
 */
class CubicCommandRegistryEdgeCasesCharacterizationTest {

    private CubicCommandRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new CubicCommandRegistry();
    }

    private byte[] resp(int lb, int cmd, byte[] data) {
        byte[] out = new byte[3 + data.length + 1];
        out[0] = 0x16;
        out[1] = (byte) lb;
        out[2] = (byte) cmd;
        System.arraycopy(data, 0, out, 3, data.length);
        out[out.length - 1] = registry.calculateChecksum(Arrays.copyOf(out, out.length - 1));
        return out;
    }

    private SingleCommand cmd(String name) {
        return registry.getCommandList().getCommand(name);
    }

    @Test
    @DisplayName("No-arg команды игнорируют аргументы и отдают тот же baseBody")
    void noArgBuildersReturnBaseBody() {
        String[] names = {"getConc", "getVersion", "getSerial", "getGasProperty",
                "setZero", "resetFactory"};
        for (String name : names) {
            SingleCommand command = cmd(name);
            assertArrayEquals(command.getBaseBody(),
                    command.build(Collections.singletonMap("bogus", "value")), name);
        }
    }

    @Test
    @DisplayName("Однобайтовый ACK: validateChecksum возвращает false, но ответ всё равно Success")
    void oneByteAckStillSuccess() {
        AnswerValues av = cmd("setZero").parse(new byte[]{0x16});

        assertNotNull(av);
        assertEquals(1.0, av.getValues()[0]);
        assertEquals("Success", av.getUnits()[0]);
    }

    @Test
    @DisplayName("extractNumericVersion: пустая строка и не-latin цифры дают -1.0; парсинг веток")
    void versionExtractionEdges() throws Exception {
        Method extract = CubicCommandRegistry.class.getDeclaredMethod(
                "extractNumericVersion", String.class);
        extract.setAccessible(true);

        assertEquals(-1.0, extract.invoke(registry, (Object) null));
        assertEquals(-1.0, extract.invoke(registry, ""));
        assertEquals(2.0, extract.invoke(registry, "V2x"));   // break после цифры
        assertEquals(2.0, extract.invoke(registry, "V2."));   // trailing dot
        assertEquals(7.0, extract.invoke(registry, "7"));     // только мажор
        assertEquals(1.23, extract.invoke(registry, "1.234")); // минор обрезается до 2 цифр
        assertEquals(-1.0, extract.invoke(registry, "V١٢"));   // Character.isDigit, но parseDouble падает
    }

    @Test
    @DisplayName("getVersion: пустая версия даёт -1.0 и не падает")
    void versionEmptyResponse() {
        AnswerValues av = cmd("getVersion").parse(resp(1, 0x1E, new byte[0]));

        assertNotNull(av);
        assertEquals(-1.0, av.getValues()[0]);
        assertEquals("", av.getUnits()[0]);
    }

    @Test
    @DisplayName("getGasProperty: чужой LB/CMD — null; битая CS и decimals=0 не ломают разбор")
    void gasPropertyEdges() {
        byte[] goodData = new byte[]{0x01, 0x5E, 0x00, 0x00, 0x02, 0x00, 0x00};
        byte[] wrongLb = resp(0x08, 0x0D, goodData);
        wrongLb[1] = 0x07;
        assertNull(cmd("getGasProperty").parse(wrongLb));

        byte[] wrongCmd = resp(0x08, 0x0D, goodData);
        wrongCmd[2] = 0x0C;
        assertNull(cmd("getGasProperty").parse(wrongCmd));

        byte[] badCs = resp(0x08, 0x0D, goodData);
        badCs[badCs.length - 1] ^= 0x55;
        AnswerValues parsed = cmd("getGasProperty").parse(badCs);
        assertNotNull(parsed);
        assertEquals(350.0, parsed.getValues()[0]);

        byte[] noDecimals = resp(0x08, 0x0D, new byte[]{0x01, 0x5E, 0x00, 0x00, 0x00, 0x00, 0x00});
        assertEquals(350.0, cmd("getGasProperty").parse(noDecimals).getValues()[0]);
    }

    @Test
    @DisplayName("ACK с битой CS и NAK с чужим вторым байтом — текущее поведение")
    void ackNakEdges() {
        byte[] badAck = resp(0x01, 0x4B, new byte[0]);
        badAck[badAck.length - 1] ^= 0x55;
        AnswerValues ack = cmd("setZero").parse(badAck);
        assertEquals(1.0, ack.getValues()[0]);
        assertEquals("Success", ack.getUnits()[0]);

        byte[] oddNak = resp(0x02, 0x4B, new byte[]{0x07});
        oddNak[0] = 0x06;
        oddNak[1] = 0x03;
        AnswerValues nak = cmd("setZero").parse(oddNak);
        assertTrue(nak.getUnits()[0].contains("code 7"));
    }
}
