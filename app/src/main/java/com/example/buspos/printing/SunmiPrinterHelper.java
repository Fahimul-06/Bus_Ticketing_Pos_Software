package com.example.buspos.printing;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.graphics.Bitmap;
import android.os.IBinder;
import android.os.RemoteException;

import woyou.aidlservice.jiuiv5.ICallback;
import woyou.aidlservice.jiuiv5.IWoyouService;

public class SunmiPrinterHelper {
    public interface ResultCallback {
        void onSuccess();
        void onError(String message);
    }

    public static boolean isSunmiDevice() {
        return PrinterPrefs.looksLikeSunmiDevice();
    }

    public static void printBitmap(Context context, Bitmap bitmap, ResultCallback callback) {
        if (!isSunmiDevice()) {
            callback.onError("This device does not look like a SUNMI POS device");
            return;
        }

        Intent intent = new Intent();
        intent.setPackage("woyou.aidlservice.jiuiv5");
        intent.setAction("woyou.aidlservice.jiuiv5.IWoyouService");

        ServiceConnection connection = new ServiceConnection() {
            @Override public void onServiceConnected(ComponentName name, IBinder service) {
                IWoyouService printer = IWoyouService.Stub.asInterface(service);
                try {
                    // Start a transaction or use a callback to ensure synchronization
                    ICallback printerCallback = new ICallback.Stub() {
                        @Override public void onRunResult(boolean isSuccess) {}
                        @Override public void onReturnString(String result) {}
                        @Override public void onRaiseException(int code, String msg) {}
                        @Override public void onPrintResult(int code, String msg) {
                            if (code == 0) callback.onSuccess();
                            else callback.onError("Print result error: " + msg);
                        }
                    };

                    printer.printerInit(printerCallback);
                    printer.setAlignment(1, printerCallback);
                    printer.printBitmap(bitmap, printerCallback);
                    printer.lineWrap(4, printerCallback);
                } catch (RemoteException e) {
                    callback.onError("SUNMI print failed: " + e.getMessage());
                } finally {
                    // Note: Unbinding too early can stop the print
                    // Consider unbinding after a small delay or in the callback
                    new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
                        try { context.unbindService(this); } catch (Exception ignored) {}
                    }, 2000);
                }
            }

            @Override public void onServiceDisconnected(ComponentName name) {
                callback.onError("SUNMI printer service disconnected");
            }
        };

        boolean bound;
        try {
            bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            callback.onError("Could not bind SUNMI printer service: " + e.getMessage());
            return;
        }
        if (!bound) {
            callback.onError("SUNMI printer service not available on this device");
        }
    }
}
