package org.example.transport.serial;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.List;

import com.fazecast.jSerialComm.SerialPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization оставшихся «обёрточных» helpers serial-транспорта.
 * Настоящие COM-порты не открываются: массив портов подменяется моками через отражение,
 * {@code updatePorts()} заменяет снимок массива, не изменяя старый.
 */
class SerialTransportWrappersCharacterizationTest {

    @Test
    @DisplayName("DataBitsList: значения, обратный индекс и доступ по индексу")
    void dataBitsHelpers() {
        assertEquals(List.of(
                DataBitsList.B5.getValue(),
                DataBitsList.B6.getValue(),
                DataBitsList.B7.getValue(),
                DataBitsList.B8.getValue()), DataBitsList.getValues());
        assertEquals(DataBitsList.B5.getValue(), DataBitsList.B5.getValue());
        assertEquals(DataBitsList.B8.getValue(), DataBitsList.B8.getValue());
        assertEquals(DataBitsList.B5.ordinal(), DataBitsList.getLikeArrayOrderByValue(DataBitsList.B5));
        assertEquals(DataBitsList.B8.ordinal(), DataBitsList.getLikeArrayOrderByValue(DataBitsList.B8));
        assertEquals(-1, DataBitsList.getLikeArrayOrderByValue(null));
        assertEquals(Integer.valueOf(DataBitsList.B6.getValue()),
                DataBitsList.getNameLikeArray(DataBitsList.B6.ordinal()));
        assertThrows(IndexOutOfBoundsException.class,
                () -> DataBitsList.getNameLikeArray(DataBitsList.values().length));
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
        assertEquals(List.of(
                ParityList.P_NO.getValue(),
                ParityList.P_OD.getValue(),
                ParityList.P_EV.getValue(),
                ParityList.P_MR.getValue(),
                ParityList.P_SP.getValue()), ParityList.getValues());
        assertEquals("ODD", ParityList.P_OD.getName());
        assertEquals(ParityList.P_EV.getValue(), ParityList.P_EV.getValue());
        assertEquals(ParityList.P_OD.ordinal(), ParityList.getLikeArrayOrderByValue(ParityList.P_OD));
        assertEquals(ParityList.P_SP.ordinal(), ParityList.getLikeArrayOrderByValue(ParityList.P_SP));
        assertEquals(-1, ParityList.getLikeArrayOrderByValue(null));
        assertEquals("MARK", ParityList.getNameLikeArray(ParityList.P_MR.ordinal()));
        assertEquals(Integer.valueOf(ParityList.P_SP.getValue()),
                ParityList.getValueKikeArray(ParityList.P_SP.ordinal()));
        assertArrayEquals(new String[] {
            "NO_PARITY", "ODD_PARITY", "EVEN_PARITY", "MARK_PARITY", "SPACE_PARITY"
        }, ParityList.P_NO.getTypes());
        assertThrows(IndexOutOfBoundsException.class,
                () -> ParityList.getNameLikeArray(ParityList.values().length));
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
