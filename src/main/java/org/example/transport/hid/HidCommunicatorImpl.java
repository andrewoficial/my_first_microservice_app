package org.example.transport.hid;

import static org.example.core.utilites.Constants.HidCommunication.HID_PACKET_SIZE;
import static org.example.core.utilites.Constants.HidCommunication.PADDING_00;
import static org.example.core.utilites.Constants.HidCommunication.PADDING_CC;
import static org.example.core.utilites.Constants.HidCommunication.READ_TIMEOUT_MS;

import java.util.Arrays;

import lombok.extern.slf4j.Slf4j;
import org.example.services.utilites.MyUtilities;
import org.hid4java.HidDevice;

@Slf4j
public class HidCommunicatorImpl implements HidCommunicator {
    private static final int BYTE_MASK = 0xFF;
    private static final int HEX_LINE = 16;

    /**
     * Sends data to HID device with zero padding
     * @param device - target HID device
     * @param data - byte array data (1 to 64 bytes). Will be padded with 00 to 64 bytes.
     */
    public void simpleSend(HidDevice device, byte[] data) {
        sendWithPadding(device, data, PADDING_00);
    }

    /**
     * Sends data to HID device with CC padding
     * @param device - target HID device
     * @param data - byte array data (1 to 64 bytes). Will be padded with CC to 64 bytes.
     */
    public void simpleSendInitial(HidDevice device, byte[] data) {
        sendWithPadding(device, data, PADDING_CC);
    }

    /**
     * Reads response from HID device
     * @param device - source HID device
     * @return response data as byte array
     */
    public byte[] readResponse(HidDevice device) {
        return basicRead(device);
    }

    private void sendWithPadding(HidDevice device, byte[] data, byte padding) {
        byte reportId = data[0];
        byte[] message = generateMessageConfigDropFirst(data, padding);
        basicSend(device, message, reportId, data, padding);
    }

    private byte[] basicRead(HidDevice device) {
        byte[] buffer = new byte[HID_PACKET_SIZE];
        int bytesRead = device.read(buffer, READ_TIMEOUT_MS);
        if (bytesRead < 0) {
            log.error("Error reading from device. Last error: " + device.getLastErrorMessage());
            logDeviceInfo(device);
        }
        return buffer;
    }

    private void basicSend(HidDevice device, byte[] message, byte reportId, byte[] originalData, byte padding) {
        int bytesSent = device.write(message, message.length, reportId);
        String paddingHex = String.format("%02X", padding);
        log.info("Payload: " + MyUtilities.bytesToHexString(originalData)
                + " rest filled with " + paddingHex + " up to " + bytesSent + " bytes");
        if (bytesSent < 1) {
            log.error("Error writing to device. Last error: " + device.getLastErrorMessage());
            logDeviceInfo(device);
        }
    }

    private void logDeviceInfo(HidDevice device) {
        log.error("Device info - Usage: " + device.getUsage() +
                ", ProductId: " + device.getProductId() +
                ", Manufacturer: " + device.getManufacturer() +
                ", IsOpen: " + device.isOpen() +
                ", Path: " + device.getPath());
    }

    public void printArrayLikeDeviceMonitor(byte[] data) {
        StringBuilder singleLine = new StringBuilder();
        StringBuilder formattedLines = new StringBuilder();

        for (int i = 0; i < data.length; i++) {
            int unsignedValue = data[i] & BYTE_MASK;
            String hexByte = String.format("%02X ", unsignedValue);

            singleLine.append(hexByte);
            formattedLines.append(hexByte);

            if ((i + 1) % HEX_LINE == 0) {
                formattedLines.append("\n");
            }
        }

        System.out.println(singleLine);
        System.out.println(formattedLines);
    }

    private byte[] generateMessageConfigDropFirst(byte[] data, byte padding) {
        if (data.length > HID_PACKET_SIZE) {
            log.warn("Message too big. Truncating to " + HID_PACKET_SIZE + " bytes");
        }

        byte[] message = new byte[HID_PACKET_SIZE];
        Arrays.fill(message, padding);

        int bytesToCopy = Math.min(HID_PACKET_SIZE, data.length) - 1; // -1 to skip reportId
        if (bytesToCopy > 0) {
            System.arraycopy(data, 1, message, 0, bytesToCopy);
        }

        return message;
    }
}
