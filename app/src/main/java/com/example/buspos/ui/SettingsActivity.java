package com.example.buspos.ui;

import android.Manifest;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.example.buspos.api.ApiClient;
import com.example.buspos.databinding.ActivitySettingsBinding;
import com.example.buspos.printing.BluetoothThermalPrinterHelper;
import com.example.buspos.printing.PrinterPrefs;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class SettingsActivity extends AppCompatActivity {
    private static final String PREFS = "bus_pos_prefs";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_ADMIN_PIN = "admin_pin";

    private ActivitySettingsBinding binding;
    private final List<String> bluetoothPrinterRows = new ArrayList<>();
    private ArrayAdapter<String> printerTypeAdapter;
    private ArrayAdapter<String> paperWidthAdapter;
    private ArrayAdapter<String> bluetoothPrinterAdapter;
    
    private boolean adminUnlocked = false;

    private final ActivityResultLauncher<String[]> bluetoothPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(),
            result -> loadPairedBluetoothPrinters(true)
    );

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySettingsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("System Settings");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        updateBackendSummary();
        
        binding.btnConfigureBackend.setOnClickListener(v -> requireAdminUnlockThen(this::showBackendConfigDialog));
        binding.btnUnlockAdmin.setOnClickListener(v -> showAdminPinDialog());
        binding.btnChangePin.setOnClickListener(v -> showChangePinDialog());
        
        setupPrinterControls();
        applyAdminLockUi();

        binding.btnLoadPrinters.setOnClickListener(v -> requireAdminUnlockThen(() -> loadPairedBluetoothPrinters(false)));
        binding.btnOpenAndroidSettings.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_SETTINGS)));

        loadPairedBluetoothPrinters(true);
    }

    @Override public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void setupPrinterControls() {
        printerTypeAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList(PrinterPrefs.TYPE_AUTO, PrinterPrefs.TYPE_SUNMI, PrinterPrefs.TYPE_BLUETOOTH));
        printerTypeAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spPrinterType.setAdapter(printerTypeAdapter);
        
        String savedType = PrinterPrefs.getPrinterType(this);
        binding.spPrinterType.setSelection(Math.max(0, printerTypeAdapter.getPosition(savedType)));
        
        binding.spPrinterType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!adminUnlocked) return;
                String chosen = (String) binding.spPrinterType.getSelectedItem();
                if (chosen != null) {
                    PrinterPrefs.savePrinterType(SettingsActivity.this, chosen);
                    updatePrinterUi();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        paperWidthAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item,
                Arrays.asList(PrinterPrefs.WIDTH_58MM, PrinterPrefs.WIDTH_80MM));
        paperWidthAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spPaperWidth.setAdapter(paperWidthAdapter);
        
        String savedWidth = PrinterPrefs.getPaperWidth(this);
        binding.spPaperWidth.setSelection(Math.max(0, paperWidthAdapter.getPosition(savedWidth)));
        
        binding.spPaperWidth.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (!adminUnlocked) return;
                String chosen = (String) binding.spPaperWidth.getSelectedItem();
                if (chosen != null) {
                    PrinterPrefs.savePaperWidth(SettingsActivity.this, chosen);
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        bluetoothPrinterAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, bluetoothPrinterRows);
        bluetoothPrinterAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spBluetoothPrinter.setAdapter(bluetoothPrinterAdapter);
        
        binding.spBluetoothPrinter.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (adminUnlocked || PrinterPrefs.getBluetoothPrinterAddress(SettingsActivity.this).isEmpty()) {
                    saveCurrentBluetoothPrinter();
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        updatePrinterUi();
    }

    private void saveCurrentBluetoothPrinter() {
        int pos = binding.spBluetoothPrinter.getSelectedItemPosition();
        if (pos >= 0 && pos < bluetoothPrinterRows.size()) {
            String row = bluetoothPrinterRows.get(pos);
            int open = row.lastIndexOf('(');
            int close = row.lastIndexOf(')');
            if (open > 0 && close > open) {
                String name = row.substring(0, open).trim();
                String address = row.substring(open + 1, close).trim();
                PrinterPrefs.saveBluetoothPrinter(this, name, address);
                updatePrinterUi();
            }
        }
    }

    private void updatePrinterUi() {
        String resolved = PrinterPrefs.getResolvedPrinterType(this);
        String savedType = PrinterPrefs.getPrinterType(this);
        String detected = PrinterPrefs.looksLikeSunmiDevice() ? "SUNMI POS detected." : "Non-SUNMI device.";
        
        String printerSummary = "Mode: " + savedType + " \u2192 " + resolved + " (" + detected + ")";
        if (PrinterPrefs.TYPE_BLUETOOTH.equals(resolved)) {
            String name = PrinterPrefs.getBluetoothPrinterName(this);
            if (name == null || name.isEmpty()) {
                printerSummary += "\n[!] No Bluetooth printer selected";
            } else {
                printerSummary += "\nSelected: " + name;
            }
        }
        
        binding.tvPrinterDetected.setText(printerSummary);
        binding.bluetoothPrinterSection.setVisibility(PrinterPrefs.TYPE_BLUETOOTH.equals(resolved) ? View.VISIBLE : View.GONE);
    }

    private void showAdminPinDialog() {
        EditText input = new EditText(this);
        input.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("Enter admin PIN");

        new AlertDialog.Builder(this)
                .setTitle(adminUnlocked ? "Admin Settings" : "Unlock Admin")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton(adminUnlocked ? "Lock" : "Unlock", (dialog, which) -> {
                    if (adminUnlocked) {
                        adminUnlocked = false;
                        applyAdminLockUi();
                    } else {
                        String entered = input.getText().toString().trim();
                        String savedPin = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_ADMIN_PIN, "2580");
                        if (savedPin.equals(entered)) {
                            adminUnlocked = true;
                            applyAdminLockUi();
                            toast("Admin settings unlocked");
                        } else toast("Incorrect PIN");
                    }
                }).show();
    }

    private void showChangePinDialog() {
        EditText input = new EditText(this);
        input.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        input.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        input.setHint("Enter new 4-digit PIN");

        new AlertDialog.Builder(this)
                .setTitle("Change Admin PIN")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    String newPin = input.getText().toString().trim();
                    if (newPin.length() >= 4) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_ADMIN_PIN, newPin).apply();
                        toast("Admin PIN updated successfully");
                    } else {
                        toast("PIN must be at least 4 digits");
                    }
                }).show();
    }

    private void requireAdminUnlockThen(Runnable action) {
        if (adminUnlocked) action.run(); else showAdminPinDialog();
    }

    private void applyAdminLockUi() {
        binding.tvAdminState.setText(adminUnlocked ? "Admin settings unlocked" : "Admin settings locked");
        binding.btnUnlockAdmin.setText(adminUnlocked ? "Lock" : "Unlock");
        binding.btnChangePin.setVisibility(adminUnlocked ? View.VISIBLE : View.GONE);
        binding.btnConfigureBackend.setEnabled(adminUnlocked);
        binding.spPrinterType.setEnabled(adminUnlocked);
        binding.spPaperWidth.setEnabled(adminUnlocked);
        binding.btnLoadPrinters.setEnabled(adminUnlocked);
        binding.spBluetoothPrinter.setEnabled(adminUnlocked);
        float alpha = adminUnlocked ? 1f : 0.55f;
        binding.spPrinterType.setAlpha(alpha);
        binding.spPaperWidth.setAlpha(alpha);
        binding.btnLoadPrinters.setAlpha(alpha);
        binding.spBluetoothPrinter.setAlpha(alpha);
        
        if (adminUnlocked) {
            saveCurrentBluetoothPrinter();
        }
    }

    private void updateBackendSummary() {
        String saved = getSavedServerUrl();
        if (saved.isEmpty()) {
            binding.tvBackendSummary.setText("Not configured");
            return;
        }
        binding.tvBackendSummary.setText("Connected: " + (saved.length() > 20 ? saved.substring(0, 17) + "..." : saved));
    }

    private void showBackendConfigDialog() {
        EditText input = new EditText(this);
        input.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        input.setPadding(dp(18), dp(14), dp(18), dp(14));
        input.setText(getSavedServerUrl());
        input.setHint("https://your-backend-domain.onrender.com/");

        new AlertDialog.Builder(this)
                .setTitle("Server Configuration")
                .setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, which) -> {
                    String url = input.getText().toString().trim();
                    if (!url.isEmpty() && !url.endsWith("/")) url += "/";
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(KEY_SERVER_URL, url).apply();
                    updateBackendSummary();
                    toast("Server URL updated. Please restart app if device ID is missing.");
                }).show();
    }

    private String getSavedServerUrl() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SERVER_URL, "https://nagarjatrav1.onrender.com/");
    }

    private void loadPairedBluetoothPrinters(boolean silent) {
        if (!ensureBluetoothPermissionIfNeeded()) return;
        List<String> printers = Arrays.asList(BluetoothThermalPrinterHelper.getPairedPrinterNames(this));
        bluetoothPrinterRows.clear();
        bluetoothPrinterRows.addAll(printers);
        if (bluetoothPrinterAdapter != null) {
            bluetoothPrinterAdapter.notifyDataSetChanged();
            String savedAddr = PrinterPrefs.getBluetoothPrinterAddress(this);
            if (!savedAddr.isEmpty()) {
                for (int i = 0; i < bluetoothPrinterRows.size(); i++) {
                    if (bluetoothPrinterRows.get(i).contains("(" + savedAddr + ")")) {
                        binding.spBluetoothPrinter.setSelection(i);
                        break;
                    }
                }
            } else if (!bluetoothPrinterRows.isEmpty()) {
                binding.spBluetoothPrinter.setSelection(0);
                saveCurrentBluetoothPrinter();
            }
        }
        updatePrinterUi();
        if (!silent) toast("Printers loaded");
    }

    private boolean ensureBluetoothPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true;
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED) return true;
        bluetoothPermissionLauncher.launch(new String[]{Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN});
        return false;
    }

    private int dp(int px) { return (int) (px * getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
