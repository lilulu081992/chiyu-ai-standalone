package com.chiyu.dialogue;

/**
 * 槽位名称。
 */
public enum SlotName {
    SERVICE,
    DOCTOR,
    DATE,
    TIME,
    NAME,
    PHONE;

    public static SlotName of(String name) {
        for (SlotName s : values()) {
            if (s.name().equalsIgnoreCase(name)) {
                return s;
            }
        }
        return null;
    }
}
