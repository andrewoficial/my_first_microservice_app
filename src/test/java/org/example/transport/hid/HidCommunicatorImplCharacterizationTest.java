package org.example.transport.hid;

import static org.example.core.utilites.Constants.HidCommunication.HID_PACKET_SIZE;
import static org.example.core.utilites.Constants.HidCommunication.PADDING_CC;
import static org.example.core.utilites.Constants.HidCommunication.READ_TIMEOUT_MS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import org.hid4java.HidDevice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Characterization HID-коммуникатора: формат 64-байтового пакета, padding и
 * поведение на ошибках чтения/записи. Нативные устройства подменяются моками.
 */
class HidCommunicatorImplCharacterizationTest {
    private static final byte REPORT_TAIL = 0x03;
    private static final byte FIRST_CC = 0x05;
    private static final byte SECOND_CC = 0x06;
    private static final byte HIGH_BIT = 0x7F;
    private static final byte FILL = (byte) 0xAA;
    private static final byte READ_A = 0x11;
    private static final byte READ_B = 0x22;
    private static final byte FULL = (byte) 0xFF;
    private static final int OVERSIZE = HID_PACKET_SIZE + 1;
    private static final int PAYLOAD_LIMIT = HID_PACKET_SIZE - 1;
    private static final int PRINT_LENGTH = 20;
    private static final int PRINTED_LINES = 3;

    private final PrintStream originalOut = System.out;

    @AfterEach
    void restoreOut() {
        System.setOut(originalOut);
    }

    @Test
    @DisplayName("simpleSend: reportId — первый байт, он не попадает в payload, хвост — нули")
    void simpleSendDropsReportIdAndPadsZero() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(HID_PACKET_SIZE);

        new HidCommunicatorImpl().simpleSend(device, new byte[]{0x01, 0x02, REPORT_TAIL});

        byte[] expected = new byte[HID_PACKET_SIZE];
        expected[0] = 0x02;
        expected[1] = REPORT_TAIL;
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(HID_PACKET_SIZE), eq((byte) 0x01));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("simpleSendInitial: тот же payload, но хвост заполняется 0xCC")
    void simpleSendInitialPadsCc() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(HID_PACKET_SIZE);

        new HidCommunicatorImpl().simpleSendInitial(device, new byte[]{FIRST_CC, SECOND_CC});

        byte[] expected = new byte[HID_PACKET_SIZE];
        Arrays.fill(expected, PADDING_CC);
        expected[0] = SECOND_CC;
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(HID_PACKET_SIZE), eq(FIRST_CC));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("payload длиной 1 байт: весь пакет — padding, write всё равно вызывается")
    void singleBytePayloadIsAllPadding() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(HID_PACKET_SIZE);

        new HidCommunicatorImpl().simpleSend(device, new byte[]{HIGH_BIT});

        byte[] expected = new byte[HID_PACKET_SIZE];
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(HID_PACKET_SIZE), eq(HIGH_BIT));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("payload 64/65 байт: обрезается до 63 байт после reportId, без исключения")
    void oversizedPayloadIsTruncated() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(HID_PACKET_SIZE);
        byte[] payload = new byte[OVERSIZE];
        Arrays.fill(payload, FILL);

        new HidCommunicatorImpl().simpleSend(device, payload);

        byte[] expected = new byte[HID_PACKET_SIZE];
        Arrays.fill(expected, 0, PAYLOAD_LIMIT, FILL);
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(HID_PACKET_SIZE), eq(FILL));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("readResponse: всегда возвращает 64-байтовый буфер, fill — по фактическому чтению")
    void readResponseReturnsFixedBuffer() {
        HidDevice device = mock(HidDevice.class);
        doAnswer(invocation -> {
            byte[] buffer = invocation.getArgument(0);
            buffer[0] = READ_A;
            buffer[1] = READ_B;
            return 2;
        }).when(device).read(any(byte[].class), anyInt());

        byte[] response = new HidCommunicatorImpl().readResponse(device);

        assertEquals(HID_PACKET_SIZE, response.length);
        assertEquals(READ_A, response[0]);
        assertEquals(READ_B, response[1]);
        assertEquals(0, response[2]);
        verify(device).read(any(byte[].class), eq(READ_TIMEOUT_MS));
    }

    @Test
    @DisplayName("readResponse: отрицательное число прочитанных байт не бросает исключение")
    void readErrorIsOnlyLogged() {
        HidDevice device = mock(HidDevice.class);
        when(device.read(any(byte[].class), anyInt())).thenReturn(-1);
        when(device.getLastErrorMessage()).thenReturn("read failed");

        byte[] response = new HidCommunicatorImpl().readResponse(device);

        assertArrayEquals(new byte[HID_PACKET_SIZE], response);
        verify(device).getLastErrorMessage();
        verify(device).getUsage();
        verify(device).getProductId();
        verify(device).getManufacturer();
        verify(device).isOpen();
        verify(device).getPath();
    }

    @Test
    @DisplayName("simpleSend: write < 1 байта логируется, но не прерывает отправку")
    void writeErrorIsOnlyLogged() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(0);
        when(device.getLastErrorMessage()).thenReturn("write failed");

        new HidCommunicatorImpl().simpleSend(device, new byte[]{0x01, 0x02});

        verify(device).getLastErrorMessage();
        verify(device).getPath();
    }

    @Test
    @DisplayName("printArrayLikeDeviceMonitor: строка в одну линию и разрывы каждые 16 байт")
    void printArrayLikeDeviceMonitor() {
        ByteArrayOutputStream sink = new ByteArrayOutputStream();
        System.setOut(new PrintStream(sink, true, StandardCharsets.UTF_8));
        byte[] data = new byte[PRINT_LENGTH];
        Arrays.fill(data, FULL);

        new HidCommunicatorImpl().printArrayLikeDeviceMonitor(data);

        String printed = sink.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("FF FF FF FF FF FF FF FF FF FF FF FF FF FF FF FF "));
        assertTrue(printed.contains("FF FF FF FF \n"));
        assertEquals(PRINTED_LINES, printed.chars().filter(c -> c == '\n').count());
    }
}
