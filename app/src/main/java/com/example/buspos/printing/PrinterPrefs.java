package com.example.buspos.printing;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Log;

public class PrinterPrefs {
    public static final String PREFS = "bus_pos_printer_prefs";
    public static final String KEY_PRINTER_TYPE = "printer_type";
    public static final String KEY_BT_PRINTER_NAME = "bt_printer_name";
    public static final String KEY_BT_PRINTER_ADDRESS = "bt_printer_address";
    public static final String KEY_PAPER_WIDTH = "paper_width";

    public static final String TYPE_AUTO = "AUTO";
    public static final String TYPE_SUNMI = "SUNMI";
    public static final String TYPE_BLUETOOTH = "BLUETOOTH";

    public static final String WIDTH_58MM = "58mm";
    public static final String WIDTH_80MM = "80mm";

    public static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static void savePrinterType(Context context, String value) {
        prefs(context).edit().putString(KEY_PRINTER_TYPE, value).commit();
    }

    public static String getPrinterType(Context context) {
        String saved = prefs(context).getString(KEY_PRINTER_TYPE, TYPE_AUTO);
        if (saved == null || saved.trim().isEmpty()) saved = TYPE_AUTO;
        return saved;
    }

    public static void savePaperWidth(Context context, String value) {
        prefs(context).edit().putString(KEY_PAPER_WIDTH, value).commit();
    }

    public static String getPaperWidth(Context context) {
        return prefs(context).getString(KEY_PAPER_WIDTH, WIDTH_58MM);
    }

    public static void saveBluetoothPrinter(Context context, String name, String address) {
        Log.d("PrinterPrefs", "Saving BT Printer: " + name + " [" + address + "]");
        prefs(context).edit()
                .putString(KEY_BT_PRINTER_NAME, name == null ? "" : name)
                .putString(KEY_BT_PRINTER_ADDRESS, address == null ? "" : address)
                .commit();
    }

    public static String getBluetoothPrinterName(Context context) {
        return prefs(context).getString(KEY_BT_PRINTER_NAME, "");
    }

    public static String getBluetoothPrinterAddress(Context context) {
        return prefs(context).getString(KEY_BT_PRINTER_ADDRESS, "");
    }

    public static boolean looksLikeSunmiDevice() {
        String brand = Build.BRAND == null ? "" : Build.BRAND.toLowerCase();
        String manufacturer = Build.MANUFACTURER == null ? "" : Build.MANUFACTURER.toLowerCase();
        String model = Build.MODEL == null ? "" : Build.MODEL.toLowerCase();
        boolean isSunmi = brand.contains("sunmi") || manufacturer.contains("sunmi") || model.contains("sunmi");
        Log.d("PrinterPrefs", "Looks like Sunmi: " + isSunmi + " (Brand: " + brand + ", Man: " + manufacturer + ")");
        return isSunmi;
    }

    public static String getResolvedPrinterType(Context context) {
        String type = getPrinterType(context);
        if (TYPE_AUTO.equals(type)) {
            return looksLikeSunmiDevice() ? TYPE_SUNMI : TYPE_BLUETOOTH;
        }
        return type;
    }
}
