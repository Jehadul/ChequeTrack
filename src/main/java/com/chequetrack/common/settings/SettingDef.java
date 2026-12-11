package com.chequetrack.common.settings;

/**
 * One setting that can be changed from Admin → System settings.
 *
 * @param key      the application.properties key it overrides (its value there is the default)
 * @param fallback used when the file does not set the key either
 */
public record SettingDef(String key, String group, String label, String help, Type type, int min, int max,
                         String fallback) {

    public enum Type {
        /** on / off */
        BOOL,
        /** a whole number between min and max */
        INT,
        /** free text (validated per key) */
        TEXT,
        /** stored encrypted, never shown back; blank input keeps the current value */
        SECRET,
        /** minutes in the UI, a Spring duration ("30m") in storage */
        MINUTES,
        /** megabytes in the UI, bytes in storage */
        MEGABYTES,
        /** HH:MM in the UI, a daily cron ("0 30 7 * * *") in storage */
        DAILY_TIME
    }

    static SettingDef bool(String key, String group, String label, String help, String fallback) {
        return new SettingDef(key, group, label, help, Type.BOOL, 0, 0, fallback);
    }

    static SettingDef integer(String key, String group, String label, String help, int min, int max, String fallback) {
        return new SettingDef(key, group, label, help, Type.INT, min, max, fallback);
    }

    static SettingDef text(String key, String group, String label, String help, String fallback) {
        return new SettingDef(key, group, label, help, Type.TEXT, 0, 0, fallback);
    }

    static SettingDef of(Type type, String key, String group, String label, String help, int min, int max, String fallback) {
        return new SettingDef(key, group, label, help, type, min, max, fallback);
    }
}
