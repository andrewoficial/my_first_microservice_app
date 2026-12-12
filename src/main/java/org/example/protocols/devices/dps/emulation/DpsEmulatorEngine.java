package org.example.protocols.devices.dps.emulation;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Протокольная логика DPS-эмулятора (FNIRSI DPS-подобный бинарный протокол F1..).
 * Без Swing/COM: принимает состояние и байты, возвращает ответы/мутации.
 */
public class DpsEmulatorEngine {

    public static class Frame {
        public final byte cmd;
        public final byte type;
        public final byte[] data;
        public Frame(byte cmd, byte type, byte[] data) {
            this.cmd = cmd;
            this.type = type;
            this.data = data;
        }
    }

    public static class HandleResult {
        public final List<byte[]> responses = new ArrayList<>();
        public final List<StateMutation> mutations = new ArrayList<>();
    }

    public interface StateMutation {
        void apply(DpsEmulatorState state);
    }

    public List<Frame> parseFrames(byte[] packet) {
        List<Frame> frames = new ArrayList<>();
        if (packet == null) return frames;
        int index = 0;
        while (index < packet.length) {
            if (packet[index] != (byte) 0xF1) {
                index++;
                continue;
            }
            if (index + 5 > packet.length) break; // minimum frame: F1 cmd type len cs (len=0)
            byte cmd = packet[index + 1];
            byte type = packet[index + 2];
            int len = packet[index + 3] & 0xFF;
            if (index + 4 + len + 1 > packet.length) break;
            byte[] data = Arrays.copyOfRange(packet, index + 4, index + 4 + len);
            frames.add(new Frame(cmd, type, data));
            index += 4 + len + 1;
        }
        return frames;
    }

    public HandleResult handlePacket(byte[] packet, DpsEmulatorState state) {
        HandleResult result = new HandleResult();
        for (Frame frame : parseFrames(packet)) {
            byte[] response = generateResponse(frame, state, result.mutations);
            if (response != null) {
                result.responses.add(response);
            }
        }
        return result;
    }

    public byte[] generateResponse(Frame frame, DpsEmulatorState state, List<StateMutation> mutations) {
        byte cmd = frame.cmd;
        byte type = frame.type;
        byte[] data = frame.data;
        if (cmd == (byte) 0xA1) {
            return generateGetResponse(type, state);
        } else if (cmd == (byte) 0xB1 || cmd == (byte) 0xC1) {
            if (cmd == (byte) 0xB1) {
                switch (type) {
                    case (byte) 0xC1: {
                        float volt = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getFloat();
                        mutations.add(s -> s.voltageSet = volt);
                        return null;
                    }
                    case (byte) 0xC2: {
                        float curr = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getFloat();
                        mutations.add(s -> s.currentSet = curr);
                        return null;
                    }
                    case (byte) 0xD6: {
                        int bright = data.length > 0 ? (data[0] & 0xFF) : 0;
                        mutations.add(s -> s.brightness = bright);
                        return null;
                    }
                    case (byte) 0xDB: {
                        boolean open = data.length > 0 && data[0] == 0x01;
                        mutations.add(s -> s.powerOutputOpen = open);
                        return null;
                    }
                    default:
                        return null;
                }
            } else {
                if (type == (byte) 0x00) {
                    boolean wake = data.length > 0 && data[0] == 0x01;
                    mutations.add(s -> s.wakeUp = wake);
                    return null;
                }
            }
            return null;
        }
        return null;
    }

    private byte[] generateGetResponse(byte type, DpsEmulatorState state) {
        switch (type) {
            case (byte) 0xE1:
                return buildResponse((byte) 0xA1, type, new byte[]{(byte) state.status});
            case (byte) 0xDE:
                return buildResponse((byte) 0xA1, type, safeBytes(state.model));
            case (byte) 0xE0:
                return buildResponse((byte) 0xA1, type, safeBytes(state.swVersion));
            case (byte) 0xDF:
                return buildResponse((byte) 0xA1, type, safeBytes(state.hwVersion));
            case (byte) 0xFF:
                try {
                    return buildResponse((byte) 0xA1, type, generateDump(state));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            case (byte) 0xC4:
                return buildResponse((byte) 0xA1, type, floatToBytes(state.temperature));
            case (byte) 0xC0:
                return buildResponse((byte) 0xA1, type, floatToBytes(state.vin));
            case (byte) 0xE2:
                return buildResponse((byte) 0xA1, type, floatToBytes(state.upperLimitVoltage));
            case (byte) 0xE3:
                return buildResponse((byte) 0xA1, type, floatToBytes(state.upperLimitCurrent));
            case (byte) 0xD6:
                return buildResponse((byte) 0xA1, type, new byte[]{(byte) state.brightness});
            case (byte) 0xDB:
                return buildResponse((byte) 0xA1, type, new byte[]{(byte) (state.powerOutputOpen ? 0x01 : 0x00)});
            case (byte) 0xC3: {
                byte[] respData = ByteBuffer.allocate(12)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .putFloat(state.measVoltOut)
                        .putFloat(state.measCurrentOut)
                        .putFloat(state.measWattOut)
                        .array();
                return buildResponse((byte) 0xA1, type, respData);
            }
            default:
                return null;
        }
    }

    public byte[] buildResponse(byte respCmd, byte type, byte[] data) {
        int len = data == null ? 0 : data.length;
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write((byte) 0xF0);
        baos.write(respCmd);
        baos.write(type);
        baos.write((byte) len);
        if (len > 0) {
            baos.write(data, 0, len);
        }
        byte[] frame = baos.toByteArray();
        byte cs = calculateCs(frame);
        byte[] out = new byte[frame.length + 1];
        System.arraycopy(frame, 0, out, 0, frame.length);
        out[frame.length] = cs;
        return out;
    }

    public static byte[] floatToBytes(float value) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putFloat(value).array();
    }

    public static byte calculateCs(byte[] data) {
        int sum = 0;
        for (int i = 2; i < data.length; i++) {
            sum += (data[i] & 0xFF);
        }
        return (byte) (sum % 256);
    }

    private static byte[] safeBytes(String s) {
        return s == null ? new byte[0] : s.getBytes();
    }

    public static byte[] generateDump(DpsEmulatorState state) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        baos.write(floatToBytes(state.vin));
        baos.write(floatToBytes(state.voltageSet));
        baos.write(floatToBytes(state.currentSet));
        byte[] zeros = new byte[12];
        baos.write(zeros);
        baos.write(floatToBytes(state.temperature));
        byte[] fixedPart = hexStringToBytes("00 00 a0 40 00 00 80 3f 00 00 a0 40 00 00 80 3f 00 00 a0 40 00 00 80 3f 00 00 a0 40 00 00 80 3f 00 00 a0 40 00 00 80 3f 00 00 a0 40 00 00 80 3f 00 00");
        baos.write(fixedPart);
        return baos.toByteArray();
    }

    public static byte[] hexStringToBytes(String hex) {
        hex = hex.replace(" ", "");
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < hex.length(); i += 2) {
            bytes[i / 2] = (byte) Integer.parseInt(hex.substring(i, i + 2), 16);
        }
        return bytes;
    }
}
