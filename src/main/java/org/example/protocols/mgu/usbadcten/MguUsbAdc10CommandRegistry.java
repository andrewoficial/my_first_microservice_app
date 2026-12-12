package org.example.protocols.mgu.usbadcten;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;

@Slf4j
public class MguUsbAdc10CommandRegistry extends DeviceCommandRegistry {

    @Override
    protected void initCommands() {
        commandList.addCommand(createGinfCmd());
        commandList.addCommand(createGconCmd());
        commandList.addCommand(createGdtaCmd());
        commandList.addCommand(createErrvCmd());
        commandList.addCommand(createErrdCmd());
    }

    private SingleCommand createGinfCmd() {
        return new SingleCommand(
                "ginf",
                "ginf - Получить информацию об устройстве",
                this::parseGinfResponse,
                500  // 4 + 72 + 2
        );
    }

    private SingleCommand createGconCmd() {
        return new SingleCommand(
                "gcon",
                "gcon - Получить калиброванные данные АЦП",
                response -> parseChannelsResponse(response, "gcon", true),
                500  // 4 + 20 + 2
        );
    }

    private SingleCommand createGdtaCmd() {
        return new SingleCommand(
                "gdta",
                "gdta - Получить сырые данные АЦП",
                response -> parseChannelsResponse(response, "gdta", false),
                500  // 4 + 20 + 2
        );
    }

    // ===== СЛУЖЕБНЫЕ ОШИБКИ =====

    private SingleCommand createErrvCmd() {
        return new SingleCommand(
                "errv",
                "errv - Ошибка значения (неверный параметр)",
                bytes -> null,  // Нет данных, возвращаем null
                4
        );
    }

    private SingleCommand createErrdCmd() {
        return new SingleCommand(
                "errd",
                "errd - Ошибка устройства (внутренняя ошибка)",
                bytes -> null,  // Нет данных, возвращаем null
                4
        );
    }

    // ===== ПАРСЕРЫ ОТВЕТОВ =====

    private AnswerValues parseGinfResponse(byte[] response) {
        try {
            if (response.length != 78) {
                log.warn("Invalid ginf response length: " + response.length);
                return null;
            }

            String cid = new String(response, 0, 4, StandardCharsets.US_ASCII);
            if (!cid.equals("ginf")) {
                log.warn("CID mismatch in ginf response");
                return null;
            }

            byte[] data = Arrays.copyOfRange(response, 4, 76);
            ByteBuffer crcBuffer = ByteBuffer.wrap(response, 76, 2).order(ByteOrder.LITTLE_ENDIAN);
            short crcReceived = crcBuffer.getShort();

            MskMguUsbAdc10 device = new MskMguUsbAdc10(); // Assuming to access calculateCrc16, or make static
            short crcCalc = device.calculateCrc16(data);
            if (crcCalc != crcReceived) {
                log.warn("CRC mismatch in ginf response: calculated " + Integer.toHexString(crcCalc) + ", received " + Integer.toHexString(crcReceived));
                return null;
            }

            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);

            byte[] manufacturerBytes = new byte[16];
            buffer.get(manufacturerBytes);
            String manufacturer = new String(manufacturerBytes, StandardCharsets.US_ASCII).trim();

            byte[] productNameBytes = new byte[16];
            buffer.get(productNameBytes);
            String productName = new String(productNameBytes, StandardCharsets.US_ASCII).trim();

            byte[] controllerNameBytes = new byte[16];
            buffer.get(controllerNameBytes);
            String controllerName = new String(controllerNameBytes, StandardCharsets.US_ASCII).trim();

            short hardwareMajor = (short) buffer.get();
            short hardwareMinor = (short) buffer.get();
            int hardwareBugfix = buffer.getShort() & 0xFFFF;

            short bootloaderMajor = (short) buffer.get();
            short bootloaderMinor = (short) buffer.get();
            int bootloaderBugfix = buffer.getShort() & 0xFFFF;

            short firmwareMajor = (short) buffer.get();
            short firmwareMinor = (short) buffer.get();
            int firmwareBugfix = buffer.getShort() & 0xFFFF;

            long serialNumber = buffer.getInt() & 0xFFFFFFFFL;

            byte[] reserved = new byte[8];
            buffer.get(reserved);

            AnswerValues answerValues = new AnswerValues(13);
            answerValues.addValue(1.0, manufacturer);
            answerValues.addValue(1.0, productName);
            answerValues.addValue(1.0, controllerName);
            answerValues.addValue(hardwareMajor, "HardwareMajor");
            answerValues.addValue(hardwareMinor, "HardwareMinor");
            answerValues.addValue(hardwareBugfix, "HardwareBugfix");
            answerValues.addValue(bootloaderMajor, "BootloaderMajor");
            answerValues.addValue(bootloaderMinor, "BootloaderMinor");
            answerValues.addValue(bootloaderBugfix, "BootloaderBugfix");
            answerValues.addValue(firmwareMajor, "FirmwareMajor");
            answerValues.addValue(firmwareMinor, "FirmwareMinor");
            answerValues.addValue(firmwareBugfix, "FirmwareBugfix");
            answerValues.addValue(serialNumber, "SerialNumber");

            return answerValues;
        }
        catch (Exception e) {
            log.error("Error parsing ginf response: " + e.getMessage());
            return null;
        }
    }

    private AnswerValues parseChannelsResponse(final byte[] response, String expectedCid, boolean calibrated) {
        log.info("Run parse " + expectedCid + " response");
        log.info("Answer: " + MyUtilities.bytesToHexString(response));
        log.info("AnswerLength: " + response.length);
        try {
            if (response.length != 26) {
                log.warn("Invalid " + expectedCid + " response length: " + response.length);
                return null;
            }

            String cid = new String(response, 0, 4, StandardCharsets.US_ASCII);
            if (!cid.equals(expectedCid)) {
                log.warn("CID mismatch in " + expectedCid + " response: " + cid);
                return null;
            }

            byte[] data = Arrays.copyOfRange(response, 4, 24);
            ByteBuffer crcBuffer = ByteBuffer.wrap(response, 24, 2).order(ByteOrder.LITTLE_ENDIAN);
            short crcReceived = crcBuffer.getShort();

            MskMguUsbAdc10 device = new MskMguUsbAdc10(); // Assuming to access, or make static
            short crcCalc = device.calculateCrc16(data);
            if (crcCalc != crcReceived) {
                log.warn("CRC mismatch in " + expectedCid + " response: calculated " + Integer.toHexString(crcCalc) + ", received " + Integer.toHexString(crcReceived));
                return null;
            }

            ByteBuffer buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            AnswerValues answerValues = new AnswerValues(10);
            for (int i = 0; i < 10; i++) {
                int rawValue = buffer.getShort() & 0xFFFF;
                if (calibrated) {
                    double value = rawValue / 10.0; // since uint16 in 100 uV = value / 10 mV
                    answerValues.addValue(value, "mV");
                }
                else {
                    answerValues.addValue(rawValue, "raw");
                }
            }
            return answerValues;
        }
        catch (Exception e) {
            log.error("Error parsing " + expectedCid + " response: " + e.getMessage());
            return null;
        }
    }
}
