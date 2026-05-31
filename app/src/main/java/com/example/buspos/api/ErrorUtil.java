package com.example.buspos.api;

import retrofit2.Response;

public class ErrorUtil {
    public static final String DEVICE_DEACTIVATED_MESSAGE = "NagarJatra deactivated this device. Contact office.";

    public static String readError(Response<?> response, String fallback) {
        try {
            if (response != null && response.errorBody() != null) {
                String raw = response.errorBody().string();
                String message = extractJsonString(raw, "message");
                if (message != null && !message.trim().isEmpty()) return message;
                String code = extractJsonString(raw, "code");
                if ("DEVICE_DEACTIVATED".equals(code)) return DEVICE_DEACTIVATED_MESSAGE;
                if (raw != null && !raw.trim().isEmpty()) return raw;
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    public static boolean isDeviceDeactivated(Response<?> response) {
        if (response == null) return false;
        if (response.code() == 403) {
            String msg = readError(response, "");
            return containsDeactivation(msg);
        }
        return false;
    }

    public static boolean containsDeactivation(String value) {
        if (value == null) return false;
        String v = value.toLowerCase();
        return v.contains("device_deactivated") || v.contains("deactivated") || v.contains("contact office");
    }

    private static String extractJsonString(String raw, String key) {
        if (raw == null) return null;
        String needle = "\"" + key + "\"";
        int idx = raw.indexOf(needle);
        if (idx < 0) return null;
        int colon = raw.indexOf(":", idx);
        if (colon < 0) return null;
        int q1 = raw.indexOf("\"", colon + 1);
        int q2 = q1 >= 0 ? raw.indexOf("\"", q1 + 1) : -1;
        if (q1 >= 0 && q2 > q1) return raw.substring(q1 + 1, q2);
        return null;
    }
}
