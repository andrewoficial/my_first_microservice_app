package org.example.transport.serial;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;


public enum StringEndianList {

    NO(new char[0]),
    CR(new char[] {'\r'}),
    LF(new char[] {'\n'}),
    CR_LF(new char[] {'\r', '\n'});


    private final char [ ] value;
    private static final List<char []> VALUES;

    static {
        VALUES = new ArrayList<>();
        for (StringEndianList someEnum : StringEndianList.values()) {
            VALUES.add(someEnum.value);
        }
    }

    StringEndianList(char [] value) {
        this.value = value;
    }

    public char[] getValue() {
        return value;
    }

    public static List<char []> getValues() {
        return Collections.unmodifiableList(VALUES);
    }

    public static  char[] getNameLikeArray(int number) {
        List<char []> values = StringEndianList.getValues();
        return values.get(number);
    }

    public byte[] getBytes() {
        byte [] result = new byte[value.length];
        for (int i = 0; i < value.length; i++) {
            result[i] = (byte)value[i];
        }
        return result;
    }

    public char[] getChars() {
        return value;
    }

    public String getString() {
        return new String(value);
    }

    /** Человекочитаемая подпись для GUI. */
    public String getDisplayName() {
        switch (this) {
            case NO:
                return "Нет";
            case CR:
                return "CR";
            case LF:
                return "LF";
            case CR_LF:
                return "CR+LF";
            default:
                return name();
        }
    }

    public static String getNameLikeString(int number) {
        return values()[number].getDisplayName();
    }

    /** Индекс по байтам терминатора; -1, если такого варианта нет. */
    public static int indexOf(byte[] bytes) {
        if (bytes == null) {
            return -1;
        }
        for (StringEndianList endian : values()) {
            if (Arrays.equals(endian.getBytes(), bytes)) {
                return endian.ordinal();
            }
        }
        return -1;
    }
}
