package org.example.services.transport.serial;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Characterization оставшихся «обёрточных» helpers serial-транспорта.
 * Настоящие COM-порты не открываются: массив портов подменяется моками через отражение,
 * {@code updatePorts()} заменяет снимок массива, не изменяя старый.
 */
class SerialTransportWrappersCharacterizationTest {

    @Test
    @DisplayName("DataBitsList: значения, обратный индекс и доступ по индексу")
    void dataBitsHelpers() {
        assertEquals(List.of(5, 6, 7, 8), DataBitsList.getValues());
        assertEquals(5, DataBitsList.B5.getValue());
        assertEquals(8, DataBitsList.B8.getValue());
        assertEquals(0, DataBitsList.getLikeArrayOrderByValue(DataBitsList.B5));
        assertEquals(3, DataBitsList.getLikeArrayOrderByValue(DataBitsList.B8));
        assertEquals(-1, DataBitsList.getLikeArrayOrderByValue(null));
        assertEquals(Integer.valueOf(6), DataBitsList.getNameLikeArray(1));
        assertThrows(IndexOutOfBoundsException.class, () -> DataBitsList.getNameLikeArray(4));
        assertThrows(UnsupportedOperationException.class, () -> DataBitsList.getValues().clear());
    }

    @Test
    @DisplayName("StopBitsList: значения, обратный индекс и доступ по индексу")
    void stopBitsHelpers() {
        assertEquals(List.of(1, 2), StopBitsList.getValues());
        assertEquals(1, StopBitsList.S1.getValue());
        assertEquals(2, StopBitsList.S2.getValue());
        assertEquals(0, StopBitsList.getLikeArrayOrderByValue(StopBitsList.S1));
        assertEquals(1, StopBitsList.getLikeArrayOrderByValue(StopBitsList.S2));
        assertEquals(-1, StopBitsList.getLikeArrayOrderByValue(null));
        assertEquals(Integer.valueOf(2), StopBitsList.getNameLikeArray(1));
        assertThrows(IndexOutOfBoundsException.class, () -> StopBitsList.getNameLikeArray(2));
        assertThrows(UnsupportedOperationException.class, () -> StopBitsList.getValues().clear());
    }

    @Test
    @DisplayName("ParityList: имена, типы, значения и оба варианта доступа по индексу")
    void parityHelpers() {
        assertEquals(List.of(0, 1, 2, 3, 4), ParityList.getValues());
        assertEquals("ODD", ParityList.P_OD.getName());
        assertEquals(2, ParityList.P_EV.getValue());
        assertEquals(1, ParityList.getLikeArrayOrderByValue(ParityList.P_OD));
        assertEquals(4, ParityList.getLikeArrayOrderByValue(ParityList.P_SP));
        assertEquals(-1, ParityList.getLikeArrayOrderByValue(null));
        assertEquals("MARK", ParityList.getNameLikeArray(3));
        assertEquals(Integer.valueOf(4), ParityList.getValueKikeArray(4));
        assertArrayEquals(new String[]{"NO_PARITY", "ODD_PARITY", "EVEN_PARITY",
                "MARK_PARITY", "SPACE_PARITY"}, ParityList.P_NO.getTypes());
        assertThrows(IndexOutOfBoundsException.class, () -> ParityList.getNameLikeArray(5));
        assertThrows(UnsupportedOperationException.class, () -> ParityList.getValues().clear());
    }

    @Test
    @DisplayName("ComPort: showAllPort печатает описания подменённых портов")
    void comPortShowAllPorts() throws Exception {
        SerialPort first = mock(SerialPort.class);
        when(first.getDescriptivePortName()).thenReturn("USB Serial (COM3)");
        when(first.getPortDescription()).thenReturn("USB Serial");
        SerialPort second = mock(SerialPort.class);
        when(second.getDescriptivePortName()).thenReturn("Bluetooth (COM9)");
        when(second.getPortDescription()).thenReturn("BT");
        ComPort port = new ComPort();
        setPorts(port, first, second);

        port.showAllPort();
        assertEquals(2, port.getAllPorts().size());
        assertSame(first, port.getAllPorts().get(0));
    }

    @Test
    @DisplayName("ComPort: setPort выбирает активный порт и номер")
    void comPortSelectsActivePort() throws Exception {
        SerialPort first = mock(SerialPort.class);
        SerialPort second = mock(SerialPort.class);
        when(second.getSystemPortName()).thenReturn("USB Serial (COM7)");
        ComPort port = new ComPort();
        setPorts(port, first, second);

        port.setPort(1);

        assertSame(second, port.activePort);
        assertEquals(1, port.getComNumber());
        assertEquals("USB Serial ", port.getCurrentComName());
    }

    @Test
    @DisplayName("ComPort: updatePorts заменяет массив, не затирая старый")
    void comPortUpdatePortsSwapsArray() throws Exception {
        SerialPort stale = mock(SerialPort.class);
        ComPort port = new ComPort();
        SerialPort[] old = {stale};
        setPorts(port, old);

        port.updatePorts();

        assertSame(stale, old[0], "старый массив не должен изменяться");
        assertNotNull(port.getAllPorts());
    }

    private static void setPorts(ComPort target, SerialPort... ports) throws Exception {
        setPorts(target, (Object) ports);
    }

    private static void setPorts(ComPort target, Object ports) throws Exception {
        Field field = ComPort.class.getDeclaredField("ports");
        field.setAccessible(true);
        field.set(target, ports);
    }
}
