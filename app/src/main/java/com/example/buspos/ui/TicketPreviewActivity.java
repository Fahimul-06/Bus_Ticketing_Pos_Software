package com.example.buspos.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.text.TextUtils;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.example.buspos.databinding.ActivityTicketPreviewBinding;
import com.example.buspos.model.Ticket;
import com.example.buspos.printing.BluetoothThermalPrinterHelper;
import com.example.buspos.printing.PrinterPrefs;
import com.example.buspos.printing.ReceiptRenderer;
import com.example.buspos.printing.SunmiPrinterHelper;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.Map;

public class TicketPreviewActivity extends AppCompatActivity {
    private ActivityTicketPreviewBinding binding;
    private Bitmap qrBitmap;
    private Bitmap receiptBitmap;

    private final ActivityResultLauncher<String[]> bluetoothPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            result -> directPrintTicket()
    );

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTicketPreviewBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        Ticket ticket = buildTicketFromIntent();
        String payload = value("payload");
        if (TextUtils.isEmpty(payload)) {
            payload = "ticketCode=" + ticket.ticketCode + "|from=" + ticket.from + "|to=" + ticket.to + "|fare=" + ticket.fare;
        }
        ticket.qrPayload = payload;

        StringBuilder info = new StringBuilder();
        info.append("Ticket Code: ").append(ticket.ticketCode)
            .append("\nFrom: ").append(ticket.from)
            .append("\nTo: ").append(ticket.to)
            .append("\nFare: ").append(ticket.fare).append(" BDT");

        if (ticket.isStudent) {
            info.append("\nOriginal Fare: ").append(ticket.originalFare).append(" BDT")
                .append("\nPassenger Type: Student (Half Fare)");
        } else {
            info.append("\nPassenger Type: Regular");
        }

        info.append("\nDistance: ").append(ticket.distanceKm).append(" km")
            .append("\nBus Companies: ").append(value("companies"))
            .append("\nGenerated At: ").append(ticket.generatedAt)
            .append("\nValid Until: ").append(ticket.expiresAt)
            .append("\nStatus: Valid for 6 hours if not scanned");

        binding.tvTicketInfo.setText(info.toString());
        binding.tvQrPayload.setText("QR Payload:\n" + payload);

        qrBitmap = generateQrBitmap(payload, 900, 900);
        if (qrBitmap != null) {
            binding.ivQr.setImageBitmap(qrBitmap);
        } else {
            toast("QR image could not be generated");
        }

        updatePrinterSummary();
        binding.btnShare.setOnClickListener(v -> shareTicket());
        binding.btnDirectPrint.setOnClickListener(v -> directPrintTicket());
        binding.btnClose.setOnClickListener(v -> finish());
    }

    private Ticket buildTicketFromIntent() {
        Ticket t = new Ticket();
        t.ticketCode = value("ticketCode");
        t.from = value("from");
        t.to = value("to");
        t.fare = getIntent().getIntExtra("fare", 0);
        t.originalFare = getIntent().getIntExtra("originalFare", t.fare);
        t.isStudent = getIntent().getBooleanExtra("isStudent", false);
        t.distanceKm = getIntent().getDoubleExtra("distance", 0);
        t.generatedAt = value("generatedAt");
        t.expiresAt = value("expiresAt");
        t.posId = value("posId");
        return t;
    }

    private void updatePrinterSummary() {
        String type = getIntent().getStringExtra("printerType");
        if (type == null || type.trim().isEmpty()) type = PrinterPrefs.getResolvedPrinterType(this);
        
        String width = getIntent().getStringExtra("paperWidth");
        if (width == null || width.trim().isEmpty()) width = PrinterPrefs.getPaperWidth(this);

        String printerSummary;
        if (PrinterPrefs.TYPE_SUNMI.equals(type)) {
            printerSummary = "Direct Thermal Print: SUNMI (" + width + ")";
        } else {
            String name = getIntent().getStringExtra("printerName");
            if (name == null || name.isEmpty()) name = PrinterPrefs.getBluetoothPrinterName(this);
            
            String address = getIntent().getStringExtra("printerAddress");
            if (address == null || address.isEmpty()) address = PrinterPrefs.getBluetoothPrinterAddress(this);
            
            printerSummary = "Direct Thermal Print: Bluetooth (" + width + ")\nPrinter: " + (name == null || name.isEmpty() ? "Not selected" : name) +
                    (address == null || address.isEmpty() ? "" : "\nMAC: " + address);
        }
        binding.tvPrinterSummary.setText(printerSummary);
    }

    private String value(String key) {
        String v = getIntent().getStringExtra(key);
        return v == null ? "" : v;
    }

    private Bitmap generateQrBitmap(String payload, int width, int height) {
        try {
            Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
            hints.put(EncodeHintType.CHARACTER_SET, StandardCharsets.UTF_8.name());
            hints.put(EncodeHintType.MARGIN, 1);
            BitMatrix bitMatrix = new MultiFormatWriter().encode(payload, BarcodeFormat.QR_CODE, width, height, hints);
            Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    bitmap.setPixel(x, y, bitMatrix.get(x, y) ? 0xFF000000 : 0xFFFFFFFF);
                }
            }
            return bitmap;
        } catch (WriterException e) {
            return null;
        }
    }

    private Bitmap captureTicketBitmap() {
        int width = binding.ticketCard.getWidth();
        int height = binding.ticketCard.getHeight();
        if (width <= 0 || height <= 0) return null;
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        binding.ticketCard.draw(canvas);
        return bitmap;
    }

    private Bitmap buildReceiptBitmap() {
        if (receiptBitmap != null) return receiptBitmap;
        Ticket ticket = buildTicketFromIntent();
        ticket.qrPayload = value("payload");
        ticket.busCompanies = java.util.Arrays.asList(value("companies").split(", "));
        String width = getIntent().getStringExtra("paperWidth");
        if (width == null || width.trim().isEmpty()) width = PrinterPrefs.getPaperWidth(this);
        boolean wide80mm = PrinterPrefs.WIDTH_80MM.equals(width);
        receiptBitmap = ReceiptRenderer.renderReceipt(this, ticket, qrBitmap, wide80mm);
        return receiptBitmap;
    }

    private void shareTicket() {
        try {
            Bitmap bitmap = captureTicketBitmap();
            if (bitmap == null) {
                toast("Ticket image is not ready yet");
                return;
            }
            File dir = new File(getExternalFilesDir(Environment.DIRECTORY_PICTURES), "tickets");
            if (!dir.exists() && !dir.mkdirs()) {
                toast("Could not create share folder");
                return;
            }
            String ticketCode = value("ticketCode");
            File file = new File(dir, "ticket_" + (ticketCode.isEmpty() ? System.currentTimeMillis() : ticketCode) + ".png");
            try (FileOutputStream out = new FileOutputStream(file)) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", file);
            Intent share = new Intent(Intent.ACTION_SEND);
            share.setType("image/png");
            share.putExtra(Intent.EXTRA_STREAM, uri);
            share.putExtra(Intent.EXTRA_SUBJECT, "Bus Ticket " + ticketCode);
            share.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(share, "Share ticket"));
        } catch (Exception e) {
            toast("Share failed: " + e.getMessage());
        }
    }

    private void directPrintTicket() {
        String type = getIntent().getStringExtra("printerType");
        if (type == null || type.trim().isEmpty()) type = PrinterPrefs.getResolvedPrinterType(this);
        
        Bitmap bitmap = buildReceiptBitmap();
        if (bitmap == null) {
            toast("Receipt image is not ready yet");
            return;
        }

        if (PrinterPrefs.TYPE_SUNMI.equals(type)) {
            SunmiPrinterHelper.printBitmap(this, bitmap, new SunmiPrinterHelper.ResultCallback() {
                @Override public void onSuccess() { runOnUiThread(() -> toast("Printed via SUNMI built-in printer")); }
                @Override public void onError(String message) { runOnUiThread(() -> toast(message)); }
            });
            return;
        }

        if (!ensureBluetoothPermissionIfNeeded()) {
            toast("Grant Bluetooth permission and tap Direct Thermal Print again");
            return;
        }

        String printerAddress = getIntent().getStringExtra("printerAddress");
        if (printerAddress == null || printerAddress.trim().isEmpty()) {
            printerAddress = PrinterPrefs.getBluetoothPrinterAddress(this);
        }
        
        if (printerAddress == null || printerAddress.trim().isEmpty()) {
            toast("No Bluetooth printer selected. Please go to Admin Settings.");
            return;
        }
        
        final String targetAddress = printerAddress;
        new Thread(() -> {
            try {
                BluetoothThermalPrinterHelper.printReceipt(this, targetAddress, bitmap);
                runOnUiThread(() -> toast("Printed via Bluetooth thermal printer"));
            } catch (Exception e) {
                runOnUiThread(() -> {
                    String msg = e.getMessage();
                    if (msg != null && msg.contains("No Bluetooth printer selected")) {
                        toast("Print failed: Go to Admin Settings to select a printer.");
                    } else {
                        toast("Bluetooth print failed: " + msg);
                    }
                });
            }
        }).start();
    }

    private boolean ensureBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        boolean connect = ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED;
        boolean scan = ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED;
        if (connect && scan) return true;
        bluetoothPermissionLauncher.launch(new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN});
        return false;
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
    }
}
