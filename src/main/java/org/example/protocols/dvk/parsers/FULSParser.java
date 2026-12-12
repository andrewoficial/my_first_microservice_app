package org.example.protocols.dvk.parsers;

import static org.example.services.utilites.MyUtilities.isCorrectNumberF;
import static org.example.services.utilites.MyUtilities.parseAsciiDigits;

import java.util.Arrays;

import org.example.services.pooling.answers.AnswerStorage;
import org.example.services.pooling.answers.AnswerValues;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class FULSParser {
    private static final Logger log = LoggerFactory.getLogger(FULSParser.class);

    /** Привязка «серийник → вкладка»; null — не пишется (тесты, эмуляция). */
    private final AnswerStorage answerStorage;

    public FULSParser() {
        this(null);
    }

    public FULSParser(AnswerStorage answerStorage) {
        this.answerStorage = answerStorage;
    }

    public AnswerValues parseFULSResponse(byte[] response) {
        AnswerValues answerValues = null;
        String responseString;

        try {
            // Convert byte array to string, assuming ASCII encoding
            responseString = new String(response, "ASCII").trim();
            // Remove trailing <0D> or any non-field characters
            if (responseString.endsWith("\r") || responseString.endsWith("<0D>")) {
                responseString = responseString.substring(0, responseString.length() - 1);
                if (responseString.endsWith("<")) {
                    responseString = responseString.substring(0, responseString.length() - 1);
                }
            }
        }
        catch (Exception e) {
            log.warn("FULS parsing: Failed to convert response to string: {}", Arrays.toString(response));
            return null;
        }

        // Split by tab delimiter
        String[] fields = responseString.split("\t");
        if (fields.length != 19) { // 17 fields + 1 serial number
            //log.warn("FULS parsing: Wrong number of fields, expected 19, got {}: {}", fields.length, responseString);
            return null;
        }

        answerValues = new AnswerValues(18); // 17 values + serial number
        double value = 0.0;
        double serialNumber = 0.0;

        // Parse each field (0 to 16) using shared utility
        for (int field = 0; field < 17; field++) {
            String fieldValue = fields[field];
            if (isCorrectNumberF(fieldValue.getBytes())) {
                // We can use byte version for consistency
                byte[] bytes = fieldValue.getBytes();
                long raw = parseAsciiDigits(bytes, 0, bytes.length);
                answerValues.addValue(raw, " Units");
            }
            else {
                log.warn("FULS parsing: Wrong number format in position ({}): {}", field, fieldValue);
                answerValues.addValue(-99.99, " " + field + "(ERR)");
                return null;
            }
        }

        // Parse serial number (field 17)
        String serialField = fields[17];
        if (isCorrectNumberF(serialField.getBytes())) {
            boolean success = true;
            boolean isNegative = false;

            for (int i = 0; i < serialField.length(); i++) {
                char c = serialField.charAt(i);
                if (c == '-' && i == 0) {
                    isNegative = true;
                    continue;
                }
                if (c >= '0' && c <= '9') {
                    serialNumber = serialNumber * 10 + (c - '0');
                }
                else {
                    success = false;
                    break;
                }
            }

                if (success) {
                serialNumber = isNegative ? -serialNumber : serialNumber;
                answerValues.addValue(serialNumber, " SN");
                if (answerStorage != null && answerStorage.getTabByIdent(String.valueOf(serialNumber)) != null) {
                    answerValues.setDirection(answerStorage.getTabByIdent(String.valueOf(serialNumber)));
                }
            }
            else {
                log.warn("FULS parsing: Invalid serial number format: {}", serialField);
                answerValues.addValue(-88.88, " SN (ERR)");
                return null;
            }
        }
        else {
            log.warn("FULS parsing: Wrong serial number format: {}", serialField);
            answerValues.addValue(-99.99, " SN (ERR)");
            return null;
        }

        log.info("FULS parsing: Successfully parsed response: {}", responseString);
        return answerValues;
    }
}
