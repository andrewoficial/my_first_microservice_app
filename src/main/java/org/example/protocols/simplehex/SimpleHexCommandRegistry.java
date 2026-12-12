package org.example.protocols.simplehex;

import lombok.extern.slf4j.Slf4j;
import org.example.protocols.command.ArgumentDescriptor;
import org.example.protocols.command.CommandType;
import org.example.protocols.command.SingleCommand;
import org.example.protocols.device.DeviceCommandRegistry;
import org.example.services.pooling.answers.AnswerValues;
import org.example.services.utilites.MyUtilities;

@Slf4j
public class SimpleHexCommandRegistry extends DeviceCommandRegistry {

    /** Таймаут ожидания ответа для hex-команды, мс. */
    private static final int SEND_HEX_TIMEOUT_MS = 500;

    @Override
    protected void initCommands() {
        commandList.addCommand(createSendHexCommand());
    }

    private SingleCommand createSendHexCommand() {
        byte[] baseBody = new byte[0];
        SingleCommand cmd = new SingleCommand(
                "sendHex",
                "sendHex [hex string] - отправить hex-последовательность (например: 00 11 22 FF)",
                "sendHex",
                baseBody,
                args -> {
                    String hexStr = (String) args.get("hex");
                    if (hexStr == null || hexStr.isEmpty()) {
                        throw new IllegalArgumentException("Hex string is empty");
                    }
                    return MyUtilities.hexStringToBytes(hexStr);
                },
                this::parseResponse,
                SEND_HEX_TIMEOUT_MS,
                CommandType.BINARY
        );
        cmd.addArgument(new ArgumentDescriptor("hex", String.class, "", null));
        return cmd;
    }

    private AnswerValues parseResponse(byte[] response) {
        AnswerValues result = new AnswerValues(1);
        result.addValue(0.0, MyUtilities.bytesToHexString(response));
        return result;
    }
}
