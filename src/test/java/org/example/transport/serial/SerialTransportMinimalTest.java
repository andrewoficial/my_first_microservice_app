package org.example.transport.serial;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Минимальная characterization-проверка serial-транспорта: helpers перечислений
 * и поведение {@link ComPort} без открытия реального порта.
 */
class SerialTransportMinimalTest {

    @Test
    @DisplayName("Перечисления baud/endian: getValue, getValues и доступ по индексу")
    void serialEnumsHelpers() {
        assertEquals(BaudRatesList.B9600.getValue(),
                BaudRatesList.getNameLikeArray(BaudRatesList.B9600.ordinal()));
        assertEquals(BaudRatesList.B115200.getValue(),
                BaudRatesList.getNameLikeArray(BaudRatesList.B115200.ordinal()).intValue());
        assertEquals(BaudRatesList.B9600.ordinal(),
                BaudRatesList.getLikeArrayOrderByValue(BaudRatesList.B9600));
        assertEquals(-1, BaudRatesList.getLikeArrayOrderByValue(null));
        assertEquals(Integer.valueOf(BaudRatesList.B57600.getValue()),
                BaudRatesList.getNameLikeArray(BaudRatesList.B57600.ordinal()));
        assertThrows(UnsupportedOperationException.class, () -> BaudRatesList.getValues().clear());

        assertArrayEquals(new byte[] {(byte) '\r', (byte) '\n'}, StringEndianList.CR_LF.getBytes());
        assertArrayEquals(new byte[] {(byte) '\r'}, StringEndianList.CR.getBytes());
        assertArrayEquals(new char[0], StringEndianList.NO.getChars());
        assertEquals("\r\n", StringEndianList.CR_LF.getString());
        assertArrayEquals(new char[] {'\n'},
                StringEndianList.getNameLikeArray(StringEndianList.LF.ordinal()));
    }

    @Test
    @DisplayName("ComPort: стартовое состояние, копия списка портов и getComNumber(null)")
    void comPortInitialState() {
        ComPort port = new ComPort();

        assertEquals(0, port.getComNumber(null));
        assertEquals(-1, port.getComNumber(mock(SerialPort.class)));
        assertEquals(0, port.getComNumber());

        ArrayList<SerialPort> ports = port.getAllPorts();
        assertNotNull(ports);
        int initialSize = ports.size();
        ports.add(mock(SerialPort.class));
        assertEquals(initialSize, port.getAllPorts().size(), "копия не должна влиять на оригинал");
        assertNotSame(ports, port.getAllPorts());
    }

    @Test
    @DisplayName("ComPort: getPort возвращает null для индексов вне снимка")
    void comPortGetPortBounds() {
        ComPort port = new ComPort();

        assertNull(port.getPort(-1));
        assertNull(port.getPort(port.getAllPorts().size()));
        assertNull(port.getPort(Integer.MAX_VALUE));
    }

    @Test
    @DisplayName("ComPort: getCurrentComName снимает '(COM...' из имени активного порта")
    void comPortCurrentName() {
        ComPort port = new ComPort();
        SerialPort active = mock(SerialPort.class);
        when(active.getSystemPortName()).thenReturn("USB Serial (COM7)");
        port.activePort = active;

        assertEquals("USB Serial ", port.getCurrentComName());

        when(active.getSystemPortName()).thenReturn(null);
        assertEquals("null", port.getCurrentComName());
    }
}
