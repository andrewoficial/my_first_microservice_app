package org.example.services.transport.hid;

import org.hid4java.HidDevice;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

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

/**
 * Characterization HID-коммуникатора: формат 64-байтового пакета, padding и
 * поведение на ошибках чтения/записи. Нативные устройства подменяются моками.
 */
class HidCommunicatorImplCharacterizationTest {

    private final PrintStream originalOut = System.out;

    @AfterEach
    void restoreOut() {
        System.setOut(originalOut);
    }

    @Test
    @DisplayName("simpleSend: reportId — первый байт, он не попадает в payload, хвост — нули")
    void simpleSendDropsReportIdAndPadsZero() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(64);

        new HidCommunicatorImpl().simpleSend(device, new byte[]{0x01, 0x02, 0x03});

        byte[] expected = new byte[64];
        expected[0] = 0x02;
        expected[1] = 0x03;
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(64), eq((byte) 0x01));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("simpleSendInitial: тот же payload, но хвост заполняется 0xCC")
    void simpleSendInitialPadsCc() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(64);

        new HidCommunicatorImpl().simpleSendInitial(device, new byte[]{0x05, 0x06});

        byte[] expected = new byte[64];
        Arrays.fill(expected, (byte) 0xCC);
        expected[0] = 0x06;
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(64), eq((byte) 0x05));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("payload длиной 1 байт: весь пакет — padding, write всё равно вызывается")
    void singleBytePayloadIsAllPadding() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(64);

        new HidCommunicatorImpl().simpleSend(device, new byte[]{0x7F});

        byte[] expected = new byte[64];
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(64), eq((byte) 0x7F));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("payload 64/65 байт: обрезается до 63 байт после reportId, без исключения")
    void oversizedPayloadIsTruncated() {
        HidDevice device = mock(HidDevice.class);
        when(device.write(any(byte[].class), anyInt(), any(byte.class))).thenReturn(64);
        byte[] payload = new byte[65];
        Arrays.fill(payload, (byte) 0xAA);

        new HidCommunicatorImpl().simpleSend(device, payload);

        byte[] expected = new byte[64];
        Arrays.fill(expected, 0, 63, (byte) 0xAA);
        org.mockito.ArgumentCaptor<byte[]> captor = org.mockito.ArgumentCaptor.forClass(byte[].class);
        verify(device).write(captor.capture(), eq(64), eq((byte) 0xAA));
        assertArrayEquals(expected, captor.getValue());
    }

    @Test
    @DisplayName("readResponse: всегда возвращает 64-байтовый буфер, fill — по фактическому чтению")
    void readResponseReturnsFixedBuffer() {
        HidDevice device = mock(HidDevice.class);
        doAnswer(invocation -> {
            byte[] buffer = invocation.getArgument(0);
            buffer[0] = 0x11;
            buffer[1] = 0x22;
            return 2;
        }).when(device).read(any(byte[].class), anyInt());

        byte[] response = new HidCommunicatorImpl().readResponse(device);

        assertEquals(64, response.length);
        assertEquals(0x11, response[0]);
        assertEquals(0x22, response[1]);
        assertEquals(0, response[2]);
        verify(device).read(any(byte[].class), eq(15));
    }

    @Test
    @DisplayName("readResponse: отрицательное число прочитанных байт не бросает исключение")
    void readErrorIsOnlyLogged() {
        HidDevice device = mock(HidDevice.class);
        when(device.read(any(byte[].class), anyInt())).thenReturn(-1);
        when(device.getLastErrorMessage()).thenReturn("read failed");

        byte[] response = new HidCommunicatorImpl().readResponse(device);

        assertArrayEquals(new byte[64], response);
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
        byte[] data = new byte[20];
        Arrays.fill(data, (byte) 0xFF);

        new HidCommunicatorImpl().printArrayLikeDeviceMonitor(data);

        String printed = sink.toString(StandardCharsets.UTF_8);
        assertTrue(printed.contains("FF FF FF FF FF FF FF FF FF FF FF FF FF FF FF FF "));
        assertTrue(printed.contains("FF FF FF FF \n"));
        assertEquals(3, printed.chars().filter(c -> c == '\n').count());
    }
}
