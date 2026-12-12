package org.example.protocols.devices.boto120.serial.emulation;

import java.nio.ByteBuffer;
import java.util.function.Consumer;

import org.example.protocols.boto.BotoModbusUtil;
import org.example.protocols.devices.emulation.EmulatorCommandLog;

/**
 * Логика эмулятора B-TH-120 E (China Modbus, FW V3.4.2): состояние регистров и
 * формирование Modbus RTU-ответов. Без Swing/COM — чтобы покрывать тестами и
 * переиспользовать из GUI.
 */
public class Boto120Emulator {

    private volatile int pv = 1605;        // текущая температура ×100 (≈16.05 °C)
    private volatile int setpoint = 2500;  // уставка ×100 (25.00 °C)
    private volatile int power = 0;        // 1 = вкл, 0 = выкл
    private volatile long lastAdvanceMs = System.currentTimeMillis();

    public synchronized int getPv() {
        return pv;
    }

    public synchronized void setPv(int pv) {
        this.pv = pv;
    }

    public synchronized int getSetpoint() {
        return setpoint;
    }

    public synchronized void setSetpoint(int setpoint) {
        this.setpoint = setpoint;
    }

    public synchronized int getPower() {
        return power;
    }

    public synchronized void setPower(int power) {
        this.power = power;
    }

    synchronized void setLastAdvanceMs(long lastAdvanceMs) {
        this.lastAdvanceMs = lastAdvanceMs;
    }

    /**
     * Движение температуры: при «вкл» ползёт к уставке, при «выкл» — к комнатной (~16 °C).
     */
    public synchronized void advanceTick(long nowMs) {
        long dtMs = nowMs - lastAdvanceMs;
        if (dtMs <= 0 || dtMs > 5000) {
            lastAdvanceMs = nowMs;
            return;
        }
        lastAdvanceMs = nowMs;
        double steps = dtMs / 1000.0;
        int target = power == 1 ? setpoint : 1600;
        if (pv < target) {
            pv = (int) Math.min(target, Math.round(pv + 5 * steps));
        } else if (pv > target) {
            pv = (int) Math.max(target, Math.round(pv - 3 * steps));
        }
    }

    public synchronized byte[] buildResponse(byte[] req, EmulatorCommandLog commandLog) {
        return buildResponse(req, commandLog, null, System.currentTimeMillis());
    }

    public synchronized byte[] buildResponse(byte[] req, EmulatorCommandLog commandLog, long nowMs) {
        return buildResponse(req, commandLog, null, nowMs);
    }

    /**
     * Формирует ответ на валидный Modbus-кадр. CRC запроса должен быть проверен вызывающим.
     */
    public synchronized byte[] buildResponse(
            byte[] req,
            EmulatorCommandLog commandLog,
            Consumer<String> uiLog,
            long nowMs) {
        int slave = req[0] & 0xFF;
        int func = req[1] & 0xFF;
        if (func == 0x03 || func == 0x04) {
            if (commandLog != null) {
                commandLog.dataRequest(BotoModbusUtil.bytesToHex(req));
            }
            int start = ((req[2] & 0xFF) << 8) | (req[3] & 0xFF);
            int quantity = ((req[4] & 0xFF) << 8) | (req[5] & 0xFF);
            if (quantity > 125) {
                quantity = 125;
            }
            advanceTick(nowMs);
            int[] values = new int[quantity];
            for (int i = 0; i < quantity; i++) {
                int reg = start + i;
                if (reg == 12) {
                    values[i] = pv;
                } else if (reg == 100) {
                    values[i] = setpoint;
                } else if (reg == 105) {
                    values[i] = power;
                }
            }
            int byteCount = quantity * 2;
            ByteBuffer buf = ByteBuffer.allocate(3 + byteCount);
            buf.put((byte) slave).put((byte) func).put((byte) byteCount);
            for (int value : values) {
                buf.putShort((short) value);
            }
            return BotoModbusUtil.appendCrc(buf.array());
        }
        if (func == 0x06) {
            int reg = ((req[2] & 0xFF) << 8) | (req[3] & 0xFF);
            int value = ((req[4] & 0xFF) << 8) | (req[5] & 0xFF);
            if (reg == 100) {
                setpoint = value;
                if (uiLog != null) {
                    uiLog.accept(String.format("     уставка → %.2f °C", value / 100.0));
                }
                if (commandLog != null) {
                    commandLog.command("установка температуры: " + String.format("%.2f", value / 100.0) + " °C");
                }
            } else if (reg == 105) {
                power = value;
                if (uiLog != null) {
                    uiLog.accept("     камера → " + (value == 1 ? "ВКЛ" : "ВЫКЛ"));
                }
                if (commandLog != null) {
                    commandLog.command(value == 1 ? "старт" : "стоп");
                }
            }
            return req;   // эхо запроса — стандартное подтверждение 0x06
        }
        if (func == 0x10) {
            ByteBuffer buf = ByteBuffer.allocate(6);
            buf.put((byte) slave).put((byte) 0x10);
            buf.put(req, 2, 4);   // адрес + количество
            return BotoModbusUtil.appendCrc(buf.array());
        }
        return BotoModbusUtil.appendCrc(new byte[]{(byte) slave, (byte) (func | 0x80), 0x01});
    }
}
