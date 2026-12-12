package org.example.transport.serial;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import lombok.Getter;

public enum ParityList {

    P_NO(0, "NO"),
    P_OD(1, "ODD"),
    P_EV(2, "EVEN"),
    P_MR(3, "MARK"),
    P_SP(4, "SPACE");

    @Getter
    private final int value;
    @Getter
    private final String name;



    static final public String[] parityTypes = {
        "NO_PARITY", "ODD_PARITY", "EVEN_PARITY", "MARK_PARITY", "SPACE_PARITY"
    };
    private static final List<Integer> VALUES;

    static {
        VALUES = new ArrayList<>();
        for (ParityList someEnum : ParityList.values()) {
            VALUES.add(someEnum.value);
        }
    }
    ParityList(int value, String name) {
        this.value = value;
        this.name = name;
    }

    public static  Integer getLikeArrayOrderByValue(ParityList value) {
        if (value == null) {
            return -1;
        }
        List<Integer> values = getValues();
        int num = 0;
        for (Integer i : values) {
            if (value.getValue() == i) {
                return num;
            }

            num++;
        }
        return -1;
    }


    public String[] getTypes() {
        return parityTypes;
    }

    public static List<Integer> getValues() {
        return Collections.unmodifiableList(VALUES);
    }

    public static  String getNameLikeArray(int number) {
        ParityList[] parityLists = ParityList.values();
        return parityLists[number].name;
    }

    public static Integer getValueKikeArray(int number) {
        List<Integer> values = ParityList.getValues();
        return values.get(number);
    }


}
