package com.example.buspos.printing;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothSocket;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.os.Build;
import android.util.Log;

import androidx.core.content.ContextCompat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.UUID;

public class BluetoothThermalPrinterHelper {
    private static final String TAG = "BTPrinterHelper";
    // Standard Serial Port Profile (SPP) UUID
    private static final UUID SPP_UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB");

    public static String[] getPairedPrinterNames(Context context) {
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) return new String[0];
        if (!hasBluetoothPermission(context)) return new String[0];
        
        try {
            Set<BluetoothDevice> bonded = adapter.getBondedDevices();
            if (bonded == null) return new String[0];
            String[] names = new String[bonded.size()];
            int i = 0;
            for (BluetoothDevice device : bonded) {
                names[i++] = device.getName() + " (" + device.getAddress() + ")";
            }
            return names;
        } catch (SecurityException e) {
            return new String[0];
        }
    }

    public static boolean hasBluetoothPermission(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static void printReceipt(Context context, String printerAddress, Bitmap bitmap) throws IOException {
        if (printerAddress == null || printerAddress.trim().isEmpty()) {
            throw new IOException("No Bluetooth printer selected. Go to Admin Settings.");
        }
        
        BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
        if (adapter == null) throw new IOException("Bluetooth is not supported on this device");
        if (!hasBluetoothPermission(context)) throw new IOException("Bluetooth permission not granted");
        if (!adapter.isEnabled()) throw new IOException("Bluetooth is turned off");

        // CRITICAL: Stop discovery. socket.connect() will almost always fail if discovery is running.
        if (adapter.isDiscovering()) {
            adapter.cancelDiscovery();
        }

        BluetoothDevice device = adapter.getRemoteDevice(printerAddress);
        BluetoothSocket socket = null;
        OutputStream outputStream = null;
        
        Log.d(TAG, "Attempting to connect to: " + device.getName() + " [" + printerAddress + "]");

        try {
            // Attempt 1: Standard SPP UUID Connection
            try {
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID);
                socket.connect();
                Log.d(TAG, "Connected via standard UUID");
            } catch (IOException e1) {
                Log.e(TAG, "Standard connection failed: " + e1.getMessage());
                
                // Attempt 2: Reflection Fallback (using channel 1)
                try {
                    Method m = device.getClass().getMethod("createRfcommSocket", int.class);
                    socket = (BluetoothSocket) m.invoke(device, 1);
                    socket.connect();
                    Log.d(TAG, "Connected via reflection");
                } catch (Exception e2) {
                    Log.e(TAG, "Reflection fallback failed: " + e2.getMessage());
                    
                    // Attempt 3: Insecure connection (bypasses some pairing/auth bugs)
                    try {
                        socket = device.createInsecureRfcommSocketToServiceRecord(SPP_UUID);
                        socket.connect();
                        Log.d(TAG, "Connected via insecure socket");
                    } catch (IOException e3) {
                        Log.e(TAG, "Insecure connection failed: " + e3.getMessage());
                        throw new IOException("Bluetooth Printer Not Connected. " +
                                "\n1. Ensure printer is ON." +
                                "\n2. Ensure it isn't connected to another phone." +
                                "\n3. Try unpairing and re-pairing in System Settings.");
                    }
                }
            }

            outputStream = socket.getOutputStream();

            // ESC/POS Initialization
            outputStream.write(new byte[]{0x1B, 0x40}); // ESC @ (Initialize)
            outputStream.write(new byte[]{0x1B, 0x61, 0x01}); // ESC a 1 (Center Alignment)
            
            // Render bitmap data
            byte[] imageCommands = bitmapToEscPosCommands(bitmap);
            outputStream.write(imageCommands);
            
            // Finishing commands
            outputStream.write(new byte[]{0x1D, 0x56, 0x42, 0x00}); // GS V 66 0 (Feed and Cut)
            outputStream.flush();
            
            // Allow mechanical buffer to clear before closing the socket
            try { Thread.sleep(1200); } catch (InterruptedException ignored) {}
            
        } finally {
            if (outputStream != null) try { outputStream.close(); } catch (Exception ignored) {}
            if (socket != null) try { socket.close(); } catch (Exception ignored) {}
        }
    }

    private static byte[] bitmapToEscPosCommands(Bitmap bitmap) throws IOException {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        
        // Split into 24-dot height chunks for ESC * printing mode
        for (int y = 0; y < height; y += 24) {
            baos.write(0x1B);
            baos.write(0x2A);
            baos.write(33); // 24-dot double density
            baos.write(width % 256);
            baos.write(width / 256);
            
            for (int x = 0; x < width; x++) {
                for (int k = 0; k < 3; k++) { // 3 bytes = 24 vertical pixels
                    int slice = 0;
                    for (int b = 0; b < 8; b++) {
                        int py = y + k * 8 + b;
                        slice <<= 1;
                        if (py < height) {
                            int color = bitmap.getPixel(x, py);
                            int gray = (((color >> 16) & 0xFF) + ((color >> 8) & 0xFF) + (color & 0xFF)) / 3;
                            if (gray < 165) slice |= 1; // Threshold for black
                        }
                    }
                    baos.write(slice);
                }
            }
            baos.write(0x0A); // Print line
        }
        return baos.toByteArray();
    }
}
