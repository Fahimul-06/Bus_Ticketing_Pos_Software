package com.example.buspos.ui;

import android.Manifest;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.Log;
import android.util.Base64;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Spinner;
import android.widget.ArrayAdapter;
import android.widget.AdapterView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.content.IntentCompat;

import com.example.buspos.api.ApiClient;
import com.example.buspos.api.ApiService;
import com.example.buspos.api.ErrorUtil;
import com.example.buspos.databinding.ActivityMainBinding;
import com.example.buspos.model.ApiResponse;
import com.example.buspos.model.DeviceInfo;
import com.example.buspos.model.DeviceRegisterRequest;
import com.example.buspos.model.NfcCardInfo;
import com.example.buspos.model.NfcRechargeRequest;
import com.example.buspos.model.NfcRegisterRequest;
import com.example.buspos.model.OtpInfo;
import com.example.buspos.model.OtpRequest;
import com.example.buspos.model.OtpVerifyRequest;
import com.example.buspos.model.OfficeNfcCardInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class MainActivity extends AppCompatActivity {
    private static final String PREFS = "bus_pos_prefs";
    private static final String KEY_SERVER_URL = "server_url";
    private static final String KEY_POS_DEVICE_ID = "pos_device_id";
    private static final String KEY_DEVICE_TOKEN = "device_token";
    private static final String KEY_ASSIGNED_STOP_NAME = "assigned_stop_name";

    private ActivityMainBinding binding;
    
    private String nfcPhotoTarget = "";
    private String nfcNidFrontBase64 = "";
    private String nfcNidBackBase64 = "";
    private String nfcStudentFrontBase64 = "";
    private String nfcStudentBackBase64 = "";
    
    private TextView activeNfcPhotoStatus = null;
    private ImageView activeNfcImagePreview = null;
    private Uri pendingCameraImageUri;
    private String pendingCameraPhotoTarget = "";
    private ImageView pendingCameraImagePreview = null;
    private TextView pendingCameraPhotoStatus = null;
    private String pendingGalleryPhotoTarget = "";
    private ImageView pendingGalleryImagePreview = null;
    private TextView pendingGalleryPhotoStatus = null;
    
    private boolean registrationInProgress = false;
    
    private NfcAdapter nfcAdapter;
    private PendingIntent nfcPendingIntent;
    private String pendingCardUID = "";
    private TextView pendingNfcStatusView = null;
    private static final String NFC_PURPOSE_REGISTRATION = "REGISTRATION";
    private static final String NFC_PURPOSE_RECHARGE = "RECHARGE";
    private String pendingNfcPurpose = NFC_PURPOSE_REGISTRATION;

    private final ActivityResultLauncher<Uri> cameraLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            success -> {
                if (success && pendingCameraImageUri != null) {
                    handleNfcImageUri(pendingCameraImageUri, pendingCameraPhotoTarget, pendingCameraImagePreview, pendingCameraPhotoStatus);
                } else {
                    toast("Photo was not captured. You can choose from gallery instead.");
                }
            }
    );

    private final ActivityResultLauncher<String> galleryLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) handleNfcImageUri(uri, pendingGalleryPhotoTarget, pendingGalleryImagePreview, pendingGalleryPhotoStatus);
                else toast("No photo selected");
            }
    );

    private final ActivityResultLauncher<String> cameraPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            granted -> {
                if (granted) openNfcCameraAfterPermission();
                else {
                    toast("Camera permission denied. Choose photo from gallery.");
                    openNfcGallery(pendingCameraPhotoTarget, pendingCameraImagePreview, pendingCameraPhotoStatus);
                }
            }
    );

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.btnHomeSettings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        binding.btnDailySales.setOnClickListener(v -> startActivity(new Intent(this, DailySalesActivity.class)));

        binding.etPosDeviceId.setEnabled(false);
        binding.etPosDeviceId.setFocusable(false);
        binding.etPosDeviceId.setText(getSavedPosDeviceIdOrPlaceholder());
        updateAssignedStopView();

        binding.btnTicketSell.setOnClickListener(v -> startActivity(new Intent(this, TicketSellActivity.class)));
        binding.btnMainRegisterNfc.setOnClickListener(v -> showNfcRegistrationDialog());
        binding.btnMainRechargeNfc.setOnClickListener(v -> showNfcRechargeDialog());

        // Retry connection on status bar click
        binding.tvStatus.setOnClickListener(v -> {
            toast("Retrying connection...");
            autoRegisterDeviceIfPossible();
        });

        autoRegisterDeviceIfPossible();
        setupNfcForegroundDispatch();
    }

    private void setupNfcForegroundDispatch() {
        nfcAdapter = NfcAdapter.getDefaultAdapter(this);
        Intent intent = new Intent(this, getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        nfcPendingIntent = PendingIntent.getActivity(this, 0, intent, flags);
    }

    @Override protected void onResume() {
        super.onResume();
        if (nfcAdapter != null && nfcPendingIntent != null) nfcAdapter.enableForegroundDispatch(this, nfcPendingIntent, null, null);
        autoRegisterDeviceIfPossible();
        checkDeviceAccessIfRegistered();
    }

    @Override protected void onPause() {
        super.onPause();
        if (nfcAdapter != null) nfcAdapter.disableForegroundDispatch(this);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        Tag tag = IntentCompat.getParcelableExtra(intent, NfcAdapter.EXTRA_TAG, Tag.class);
        if (tag == null) return;
        pendingCardUID = bytesToHex(tag.getId());
        if (NFC_PURPOSE_RECHARGE.equals(pendingNfcPurpose)) {
            if (pendingNfcStatusView != null) {
                pendingNfcStatusView.setText("Passenger NFC card detected for recharge: " + pendingCardUID);
            }
            toast("Passenger NFC card detected");
        } else {
            if (pendingNfcStatusView != null) pendingNfcStatusView.setText("Checking office NFC database: " + pendingCardUID);
            checkOfficeRegisteredCard(pendingCardUID);
        }
    }

    private void checkOfficeRegisteredCard(String cardUid) {
        if (cardUid == null || cardUid.isEmpty()) return;
        api().checkOfficeNfcCard(cardUid).enqueue(new Callback<ApiResponse<OfficeNfcCardInfo>>() {
            @Override public void onResponse(Call<ApiResponse<OfficeNfcCardInfo>> c, Response<ApiResponse<OfficeNfcCardInfo>> r) {
                if (r.isSuccessful()) {
                    if (pendingNfcStatusView != null) pendingNfcStatusView.setText("Office registered NFC card: " + cardUid);
                    toast("Office registered NFC card detected");
                } else {
                    String msg = readError(r, "This NFC card is not registered by Nagar Jatra office");
                    if (pendingNfcStatusView != null) pendingNfcStatusView.setText("Rejected: " + msg);
                    showMessage("NFC Card Not Allowed", msg);
                    pendingCardUID = "";
                }
            }
            @Override public void onFailure(Call<ApiResponse<OfficeNfcCardInfo>> c, Throwable t) {
                if (pendingNfcStatusView != null) pendingNfcStatusView.setText("Could not verify NFC card from office database.");
                showMessage("No Network", "Could not verify NFC card: " + t.getMessage());
                pendingCardUID = "";
            }
        });
    }

    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        if (bytes != null) for (byte b : bytes) sb.append(String.format("%02X", b));
        return sb.toString();
    }

    private void startWaitingForNfc(TextView statusView) {
        startWaitingForNfc(statusView, NFC_PURPOSE_REGISTRATION);
    }

    private void startWaitingForNfc(TextView statusView, String purpose) {
        pendingNfcStatusView = statusView;
        pendingNfcPurpose = purpose == null ? NFC_PURPOSE_REGISTRATION : purpose;
        if (nfcAdapter == null) {
            statusView.setText("This device has no NFC reader.");
            return;
        }
        if (!nfcAdapter.isEnabled()) {
            statusView.setText("NFC is turned off.");
            return;
        }
        statusView.setText(NFC_PURPOSE_RECHARGE.equals(pendingNfcPurpose)
                ? "Ready. Tap passenger NFC card for recharge."
                : "Ready. Tap office-registered blank NFC card.");
    }

    private String getSavedServerUrl() {
        return getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_SERVER_URL, "https://nagarjatrav1.onrender.com/");
    }

    private String getSavedPosDeviceIdOrPlaceholder() {
        String id = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_POS_DEVICE_ID, "");
        return id.isEmpty() ? "Auto-registering..." : id;
    }

    private String getAndroidId() {
        return Settings.Secure.getString(getContentResolver(), Settings.Secure.ANDROID_ID);
    }

    private void updateConnectionStatus(String status, int colorResId) {
        if (binding == null) return;
        binding.tvStatus.setText("Status: " + status);
        int color = ContextCompat.getColor(this, colorResId);
        binding.tvStatus.setTextColor(color);
        binding.tvStatus.setBackgroundTintList(ColorStateList.valueOf(color));
        binding.tvStatus.setBackgroundTintMode(android.graphics.PorterDuff.Mode.SRC_ATOP);
        if (binding.tvStatus.getBackground() != null) {
            binding.tvStatus.getBackground().setAlpha(45);
        }
    }

    private void setOperationalEnabled(boolean enabled) {
        if (binding == null) return;
        binding.btnTicketSell.setEnabled(enabled);
        binding.btnDailySales.setEnabled(enabled);
        binding.btnMainRegisterNfc.setEnabled(enabled);
        binding.btnMainRechargeNfc.setEnabled(enabled);
    }

    private void showDeviceDeactivated() {
        updateConnectionStatus("NagarJatra deactivated this device. Contact office.", com.example.buspos.R.color.danger);
        binding.etPosDeviceId.setText("DEACTIVATED");
        setOperationalEnabled(false);
    }

    private boolean isDeviceInactive(DeviceInfo info) {
        if (info == null) return false;
        if (Boolean.FALSE.equals(info.isActive) || Boolean.FALSE.equals(info.active)) return true;
        if (info.status != null && info.status.toLowerCase().contains("deactiv")) return true;
        if (info.message != null && ErrorUtil.containsDeactivation(info.message)) return true;
        return false;
    }

    private void checkDeviceAccessIfRegistered() {
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String posId = prefs.getString(KEY_POS_DEVICE_ID, "");
        String token = prefs.getString(KEY_DEVICE_TOKEN, "");
        if (posId.isEmpty() || token.isEmpty() || posId.contains("DEACTIVATED")) return;
        api().getDailySales(posId).enqueue(new Callback<ApiResponse<com.example.buspos.model.DailySales>>() {
            @Override public void onResponse(Call<ApiResponse<com.example.buspos.model.DailySales>> c, Response<ApiResponse<com.example.buspos.model.DailySales>> r) {
                if (r.isSuccessful()) {
                    binding.etPosDeviceId.setText(posId);
                    updateConnectionStatus("Active", com.example.buspos.R.color.success);
                    setOperationalEnabled(true);
                    refreshDeviceProfile();
                } else {
                    String msg = ErrorUtil.readError(r, "HTTP " + r.code());
                    if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                    else if (msg.toLowerCase().contains("device token") || msg.toLowerCase().contains("authorization token") || r.code() == 401) {
                        prefs.edit().remove(KEY_DEVICE_TOKEN).apply();
                        updateConnectionStatus("Refreshing device token...", com.example.buspos.R.color.warning);
                        autoRegisterDeviceIfPossible();
                    }
                    else updateConnectionStatus("Server responded: " + r.code(), com.example.buspos.R.color.warning);
                }
            }
            @Override public void onFailure(Call<ApiResponse<com.example.buspos.model.DailySales>> c, Throwable t) {
                updateConnectionStatus("No network", com.example.buspos.R.color.danger);
            }
        });
    }

    private void autoRegisterDeviceIfPossible() {
        if (registrationInProgress) return;
        
        SharedPreferences prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        String existingId = prefs.getString(KEY_POS_DEVICE_ID, "");
        if (!existingId.isEmpty()) {
            binding.etPosDeviceId.setText(existingId);
        }

        // Always refresh device registration on startup. This prevents old saved JWT tokens
        // from breaking the POS after backend redeploys, MongoDB resets, or JWT_SECRET changes.
        registrationInProgress = true;
        updateConnectionStatus("Checking device...", com.example.buspos.R.color.warning);
        if (existingId.isEmpty()) binding.etPosDeviceId.setText("Requesting ID...");
        
        DeviceRegisterRequest request = new DeviceRegisterRequest("POS", getAndroidId(), Build.MANUFACTURER, Build.MODEL, Build.BRAND, "1.0.0");
        ApiClient.getApiService(getSavedServerUrl(), "").registerDevice(request).enqueue(new Callback<ApiResponse<DeviceInfo>>() {
            @Override public void onResponse(Call<ApiResponse<DeviceInfo>> c, Response<ApiResponse<DeviceInfo>> r) {
                registrationInProgress = false;
                if (r.isSuccessful() && r.body() != null && r.body().data != null) {
                    String newId = r.body().data.deviceId;
                    String token = r.body().data.deviceToken != null && !r.body().data.deviceToken.isEmpty() ? r.body().data.deviceToken : r.body().data.token;
                    if (isDeviceInactive(r.body().data)) {
                        showDeviceDeactivated();
                        return;
                    }
                    if (token == null) token = "";
                    String assignedStop = r.body().data.assignedStopName == null ? "" : r.body().data.assignedStopName.trim();
                    prefs.edit()
                            .putString(KEY_POS_DEVICE_ID, newId)
                            .putString(KEY_DEVICE_TOKEN, token)
                            .putString(KEY_ASSIGNED_STOP_NAME, assignedStop)
                            .apply();
                    binding.etPosDeviceId.setText(newId);
                    updateAssignedStopView();
                    updateConnectionStatus("Active", com.example.buspos.R.color.success);
                    setOperationalEnabled(true);
                    refreshDeviceProfile();
                } else {
                    String msg = ErrorUtil.readError(r, "Registration failed");
                    if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                    else {
                        updateConnectionStatus("Reg. Failed (" + r.code() + ")", com.example.buspos.R.color.danger);
                        binding.etPosDeviceId.setText("Error " + r.code());
                    }
                }
            }
            @Override public void onFailure(Call<ApiResponse<DeviceInfo>> c, Throwable t) {
                registrationInProgress = false;
                updateConnectionStatus("No network", com.example.buspos.R.color.danger);
                binding.etPosDeviceId.setText("No network");
                setOperationalEnabled(false);
            }
        });
    }

    private void updateAssignedStopView() {
        if (binding == null) return;
        String stop = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_ASSIGNED_STOP_NAME, "");
        if (stop == null || stop.trim().isEmpty()) {
            binding.tvAssignedStop.setText("Not assigned by admin");
        } else {
            binding.tvAssignedStop.setText(stop.trim());
        }
    }

    private void refreshDeviceProfile() {
        String token = getSavedDeviceToken();
        if (token == null || token.isEmpty()) return;
        api().getMyDevice().enqueue(new Callback<ApiResponse<DeviceInfo>>() {
            @Override public void onResponse(Call<ApiResponse<DeviceInfo>> c, Response<ApiResponse<DeviceInfo>> r) {
                if (r.isSuccessful() && r.body() != null && r.body().data != null) {
                    DeviceInfo info = r.body().data;
                    String assignedStop = info.assignedStopName == null ? "" : info.assignedStopName.trim();
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                            .putString(KEY_ASSIGNED_STOP_NAME, assignedStop)
                            .apply();
                    updateAssignedStopView();
                    if (isDeviceInactive(info)) showDeviceDeactivated();
                } else if (r.code() == 401) {
                    getSharedPreferences(PREFS, MODE_PRIVATE).edit().remove(KEY_DEVICE_TOKEN).apply();
                    autoRegisterDeviceIfPossible();
                }
            }
            @Override public void onFailure(Call<ApiResponse<DeviceInfo>> c, Throwable t) {
                updateAssignedStopView();
            }
        });
    }

    private String getSavedDeviceToken() { return getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_DEVICE_TOKEN, ""); }

    private ApiService api() { return ApiClient.getApiService(getSavedServerUrl(), getSavedDeviceToken()); }

    private void showNfcRegistrationDialog() {
        pendingCardUID = "";
        resetNfcPhotoState();
        String posDeviceId = binding.etPosDeviceId.getText().toString().trim();
        if (posDeviceId.startsWith("Auto") || posDeviceId.startsWith("Requesting") || posDeviceId.startsWith("Offline") || posDeviceId.startsWith("No network") || posDeviceId.startsWith("DEACTIVATED") || getSavedDeviceToken().isEmpty()) { 
            toast("POS not registered / offline"); 
            return; 
        }

        android.widget.ScrollView scroll = new android.widget.ScrollView(this);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(18), dp(12), dp(18), dp(12));
        scroll.addView(wrap);

        EditText name = makeDialogInput(wrap, "Full Name *");
        EditText phone = makeDialogInput(wrap, "Phone Number *");
        EditText nidNumber = makeDialogInput(wrap, "NID Number");
        EditText birthDate = makeDialogInput(wrap, "Birth Date (YYYY-MM-DD) *");

        makeDialogLabel(wrap, "NID Front Photo");
        ImageView ivNidFront = new ImageView(this); ivNidFront.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(120)));
        ivNidFront.setScaleType(ImageView.ScaleType.CENTER_CROP); ivNidFront.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        wrap.addView(ivNidFront);
        TextView tvNidFrontStatus = makeDialogLabel(wrap, "Not added");
        Button btnNidFront = new Button(this); btnNidFront.setText("Capture NID Front"); wrap.addView(btnNidFront);
        btnNidFront.setOnClickListener(v -> captureNfcPhoto("NID_FRONT", ivNidFront, tvNidFrontStatus));

        makeDialogLabel(wrap, "NID Back Photo");
        ImageView ivNidBack = new ImageView(this); ivNidBack.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(120)));
        ivNidBack.setScaleType(ImageView.ScaleType.CENTER_CROP); ivNidBack.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        wrap.addView(ivNidBack);
        TextView tvNidBackStatus = makeDialogLabel(wrap, "Not added");
        Button btnNidBack = new Button(this); btnNidBack.setText("Capture NID Back"); wrap.addView(btnNidBack);
        btnNidBack.setOnClickListener(v -> captureNfcPhoto("NID_BACK", ivNidBack, tvNidBackStatus));

        CheckBox cbIsStudent = new CheckBox(this); cbIsStudent.setText("Is Student?"); wrap.addView(cbIsStudent);
        LinearLayout studentSection = new LinearLayout(this); studentSection.setOrientation(LinearLayout.VERTICAL);
        studentSection.setVisibility(View.GONE);
        wrap.addView(studentSection);

        cbIsStudent.setOnCheckedChangeListener((v, checked) -> studentSection.setVisibility(checked ? View.VISIBLE : View.GONE));

        EditText instName = makeDialogInput(studentSection, "Institution Name *");

        makeDialogLabel(studentSection, "Student Type *");
        Spinner spStudentType = makeDialogSpinner(studentSection, new String[]{"Select student type", "School student", "College student", "University student"});

        makeDialogLabel(studentSection, "University Program");
        Spinner spUniversityProgram = makeDialogSpinner(studentSection, new String[]{"Select program", "Undergraduate", "Masters"});
        spUniversityProgram.setVisibility(View.GONE);

        makeDialogLabel(studentSection, "Class / Year *");
        Spinner spClassYear = makeDialogSpinner(studentSection, new String[]{"Select class/year"});

        spStudentType.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String type = String.valueOf(spStudentType.getSelectedItem());
                spUniversityProgram.setVisibility("University student".equals(type) ? View.VISIBLE : View.GONE);
                if ("School student".equals(type)) {
                    setSpinnerItems(spClassYear, new String[]{"Select class", "Class 1", "Class 2", "Class 3", "Class 4", "Class 5", "Class 6", "Class 7", "Class 8", "Class 9", "Class 10"});
                } else if ("College student".equals(type)) {
                    setSpinnerItems(spClassYear, new String[]{"Select year", "1st Year", "2nd Year"});
                } else if ("University student".equals(type)) {
                    setSpinnerItems(spClassYear, new String[]{"Select program first"});
                } else {
                    setSpinnerItems(spClassYear, new String[]{"Select class/year"});
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        spUniversityProgram.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                String type = String.valueOf(spStudentType.getSelectedItem());
                String program = String.valueOf(spUniversityProgram.getSelectedItem());
                if (!"University student".equals(type)) return;
                if ("Undergraduate".equals(program)) {
                    setSpinnerItems(spClassYear, new String[]{"Select year", "1st Year", "2nd Year", "3rd Year", "4th Year"});
                } else if ("Masters".equals(program)) {
                    setSpinnerItems(spClassYear, new String[]{"Select year", "1st Year", "2nd Year"});
                } else {
                    setSpinnerItems(spClassYear, new String[]{"Select program first"});
                }
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });

        EditText idCardExpiry = makeDialogInput(studentSection, "ID Card Validity (YYYY-MM-DD)");

        makeDialogLabel(studentSection, "Student ID Front Photo");
        ImageView ivStudentFront = new ImageView(this); ivStudentFront.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(120)));
        ivStudentFront.setScaleType(ImageView.ScaleType.CENTER_CROP); ivStudentFront.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        studentSection.addView(ivStudentFront);
        TextView tvStudentFrontStatus = makeDialogLabel(studentSection, "Not added");
        Button btnStudentFront = new Button(this); btnStudentFront.setText("Capture Student ID Front"); studentSection.addView(btnStudentFront);
        btnStudentFront.setOnClickListener(v -> captureNfcPhoto("STUDENT_FRONT", ivStudentFront, tvStudentFrontStatus));

        makeDialogLabel(studentSection, "Student ID Back Photo");
        ImageView ivStudentBack = new ImageView(this); ivStudentBack.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(120)));
        ivStudentBack.setScaleType(ImageView.ScaleType.CENTER_CROP); ivStudentBack.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        studentSection.addView(ivStudentBack);
        TextView tvStudentBackStatus = makeDialogLabel(studentSection, "Not added");
        Button btnStudentBack = new Button(this); btnStudentBack.setText("Capture Student ID Back"); studentSection.addView(btnStudentBack);
        btnStudentBack.setOnClickListener(v -> captureNfcPhoto("STUDENT_BACK", ivStudentBack, tvStudentBackStatus));

        EditText otp = makeDialogInput(wrap, "OTP *");
        TextView cardStatus = makeDialogLabel(wrap, "Tap card now");
        Button tapBtn = new Button(this); tapBtn.setText("Tap NFC Card"); wrap.addView(tapBtn);
        tapBtn.setOnClickListener(v -> startWaitingForNfc(cardStatus));

        Button sendOtp = new Button(this); sendOtp.setText("Send OTP"); wrap.addView(sendOtp);
        sendOtp.setOnClickListener(v -> {
            OtpRequest otpReq = new OtpRequest(phone.getText().toString().trim());
            otpReq.name = name.getText().toString().trim();
            otpReq.nidNumber = nidNumber.getText().toString().trim();
            otpReq.birthDate = birthDate.getText().toString().trim();
            otpReq.nidFrontImageBase64 = nfcNidFrontBase64;
            otpReq.nidBackImageBase64 = nfcNidBackBase64;
            otpReq.isStudent = cbIsStudent.isChecked();

            String missing = "";
            if (otpReq.name.isEmpty()) missing += "\n- Passenger name";
            if (otpReq.phone.isEmpty() || otpReq.phone.length() < 8) missing += "\n- Valid phone number";
            if (otpReq.nidNumber.isEmpty()) missing += "\n- NID number";
            if (otpReq.birthDate.isEmpty()) missing += "\n- Birth date";
            if (otpReq.nidFrontImageBase64 == null || otpReq.nidFrontImageBase64.isEmpty()) missing += "\n- NID front photo";
            if (otpReq.nidBackImageBase64 == null || otpReq.nidBackImageBase64.isEmpty()) missing += "\n- NID back photo";

            if (otpReq.isStudent) {
                otpReq.institutionName = instName.getText().toString().trim();
                otpReq.className = buildStudentClassName(spStudentType, spUniversityProgram, spClassYear);
                otpReq.idCardExpirationDate = idCardExpiry.getText().toString().trim();
                otpReq.institutionIdFrontImageBase64 = nfcStudentFrontBase64;
                otpReq.institutionIdBackImageBase64 = nfcStudentBackBase64;

                if (otpReq.institutionName.isEmpty()) missing += "\n- Institution name";
                if (otpReq.className.isEmpty()) missing += "\n- Class";
                if (otpReq.idCardExpirationDate.isEmpty()) missing += "\n- Student ID expiry date";
                if (otpReq.institutionIdFrontImageBase64 == null || otpReq.institutionIdFrontImageBase64.isEmpty()) missing += "\n- Student ID front photo";
                if (otpReq.institutionIdBackImageBase64 == null || otpReq.institutionIdBackImageBase64.isEmpty()) missing += "\n- Student ID back photo";
            }

            if (!missing.isEmpty()) {
                showMessage("Complete Registration Form", "Please fill these required fields before sending OTP:" + missing);
                return;
            }

            api().sendNfcOtp(otpReq).enqueue(new Callback<ApiResponse<OtpInfo>>() {
                @Override public void onResponse(Call<ApiResponse<OtpInfo>> c, Response<ApiResponse<OtpInfo>> r) {
                    if (r.isSuccessful()) showMessage("OTP Sent", "OTP has been sent to the passenger phone number.");
                    else {
                        String msg = ErrorUtil.readError(r, "OTP send failed");
                        if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                        showMessage("NFC Registration", msg);
                    }
                }
                @Override public void onFailure(Call<ApiResponse<OtpInfo>> c, Throwable t) { showMessage("No Network", "Could not send OTP: " + t.getMessage()); }
            });
        });

        new AlertDialog.Builder(this)
                .setTitle("NFC Registration")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Register", (d, w) -> {
                    NfcRegisterRequest req = new NfcRegisterRequest();
                    req.name = name.getText().toString().trim();
                    req.phone = phone.getText().toString().trim();
                    req.nidNumber = nidNumber.getText().toString().trim();
                    req.birthDate = birthDate.getText().toString().trim();
                    req.otp = otp.getText().toString().trim();
                    req.nidFrontImageBase64 = nfcNidFrontBase64;
                    req.nidBackImageBase64 = nfcNidBackBase64;
                    req.isStudent = cbIsStudent.isChecked();
                    
                    if (req.name.isEmpty() || req.phone.isEmpty() || req.nidNumber.isEmpty() || req.birthDate.isEmpty()) {
                        toast("Name, phone, NID and birth date are required");
                        return;
                    }

                    if (req.isStudent) {
                        req.institutionName = instName.getText().toString().trim();
                        req.className = buildStudentClassName(spStudentType, spUniversityProgram, spClassYear);
                        req.idCardExpirationDate = idCardExpiry.getText().toString().trim();
                        req.institutionIdFrontImageBase64 = nfcStudentFrontBase64;
                        req.institutionIdBackImageBase64 = nfcStudentBackBase64;
                        
                        if (req.institutionName.isEmpty()) {
                            toast("Institution name is required for students");
                            return;
                        }
                    }

                    req.cardUID = pendingCardUID;
                    req.posDeviceId = posDeviceId;
                    registerNfcCard(req);
                }).show();
    }

    private Spinner makeDialogSpinner(LinearLayout wrap, String[] items) {
        Spinner spinner = new Spinner(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(8);
        spinner.setLayoutParams(lp);
        setSpinnerItems(spinner, items);
        wrap.addView(spinner);
        return spinner;
    }

    private void setSpinnerItems(Spinner spinner, String[] items) {
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
    }

    private String buildStudentClassName(Spinner spStudentType, Spinner spUniversityProgram, Spinner spClassYear) {
        String type = spStudentType.getSelectedItem() == null ? "" : String.valueOf(spStudentType.getSelectedItem()).trim();
        String program = spUniversityProgram.getSelectedItem() == null ? "" : String.valueOf(spUniversityProgram.getSelectedItem()).trim();
        String classYear = spClassYear.getSelectedItem() == null ? "" : String.valueOf(spClassYear.getSelectedItem()).trim();

        if (type.startsWith("Select") || classYear.startsWith("Select")) return "";
        if ("University student".equals(type)) {
            if (program.startsWith("Select")) return "";
            return program + " - " + classYear;
        }
        return classYear;
    }

    private Bitmap scaleBitmapForUpload(Bitmap bitmap, int maxWidth) {
        if (bitmap.getWidth() <= maxWidth) return bitmap;
        int newHeight = Math.max(1, Math.round(maxWidth * (bitmap.getHeight() / (float) bitmap.getWidth())));
        return Bitmap.createScaledBitmap(bitmap, maxWidth, newHeight, true);
    }

    private EditText makeDialogInput(LinearLayout wrap, String hint) {
        EditText et = new EditText(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        et.setLayoutParams(lp);
        et.setHint(hint);
        et.setPadding(dp(14), dp(14), dp(14), dp(14));
        et.setBackgroundResource(com.example.buspos.R.drawable.bg_input);
        wrap.addView(et);
        return et;
    }

    private TextView makeDialogLabel(LinearLayout wrap, String text) {
        TextView tv = new TextView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(14);
        tv.setLayoutParams(lp);
        tv.setText(text);
        tv.setTextColor(ContextCompat.getColor(this, com.example.buspos.R.color.text_primary));
        wrap.addView(tv);
        return tv;
    }

    private void captureNfcPhoto(String target, ImageView preview, TextView status) {
        // Keep a dedicated target for each button. This prevents Student ID front photo
        // from being saved into the wrong slot after permission/camera/gallery callbacks.
        nfcPhotoTarget = target;
        activeNfcImagePreview = preview;
        activeNfcPhotoStatus = status;

        new AlertDialog.Builder(this)
                .setTitle("Add " + photoTargetLabel(target))
                .setItems(new CharSequence[]{"Take photo with camera", "Choose from gallery"}, (dialog, which) -> {
                    if (which == 0) openNfcCamera(target, preview, status);
                    else openNfcGallery(target, preview, status);
                })
                .show();
    }

    private void openNfcGallery(String target, ImageView preview, TextView status) {
        nfcPhotoTarget = target;
        pendingGalleryPhotoTarget = target;
        pendingGalleryImagePreview = preview;
        pendingGalleryPhotoStatus = status;
        if (status != null) status.setText("Opening gallery for " + photoTargetLabel(target) + "...");
        galleryLauncher.launch("image/*");
    }

    private void openNfcCamera(String target, ImageView preview, TextView status) {
        nfcPhotoTarget = target;
        pendingCameraPhotoTarget = target;
        pendingCameraImagePreview = preview;
        pendingCameraPhotoStatus = status;
        activeNfcImagePreview = preview;
        activeNfcPhotoStatus = status;
        if (status != null) status.setText("Opening camera for " + photoTargetLabel(target) + "...");
        if (Build.VERSION.SDK_INT >= 23 && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            return;
        }
        openNfcCameraAfterPermission();
    }

    private void openNfcCameraAfterPermission() {
        try {
            // Do not recalculate the target from global state here. Use the saved callback target.
            if (pendingCameraPhotoTarget == null || pendingCameraPhotoTarget.trim().isEmpty()) {
                pendingCameraPhotoTarget = nfcPhotoTarget;
            }
            if (pendingCameraImagePreview == null) pendingCameraImagePreview = activeNfcImagePreview;
            if (pendingCameraPhotoStatus == null) pendingCameraPhotoStatus = activeNfcPhotoStatus;
            File dir = getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES);
            if (dir != null && !dir.exists()) dir.mkdirs();
            File photoFile = File.createTempFile("nfc_" + safePhotoTarget(pendingCameraPhotoTarget) + "_", ".jpg", dir);
            pendingCameraImageUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", photoFile);
            cameraLauncher.launch(pendingCameraImageUri);
        } catch (Exception e) {
            Log.e("NagarJatraPOS", "Camera open failed for " + pendingCameraPhotoTarget, e);
            toast("Camera error. Please choose photo from gallery.");
            openNfcGallery(pendingCameraPhotoTarget, pendingCameraImagePreview, pendingCameraPhotoStatus);
        }
    }

    private String safePhotoTarget(String target) {
        if (target == null || target.trim().isEmpty()) return "PHOTO";
        return target.replaceAll("[^A-Za-z0-9_]", "_");
    }

    private void handleNfcImageUri(Uri uri, String target, ImageView preview, TextView status) {
        try {
            if (target == null || target.trim().isEmpty()) target = nfcPhotoTarget;
            Bitmap bitmap;
            try (InputStream is = getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(is);
            }
            if (bitmap != null) {
                Bitmap scaled = scaleBitmapForUpload(bitmap, 1000);
                if (preview != null) preview.setImageBitmap(scaled);
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                scaled.compress(Bitmap.CompressFormat.JPEG, 72, baos);
                String base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
                setNfcPhotoBase64(target, base64);
                if (status != null) status.setText(photoTargetLabel(target) + " added");
                toast(photoTargetLabel(target) + " added");
            } else {
                toast("Could not read selected photo");
            }
        } catch (Exception e) {
            Log.e("NagarJatraPOS", "Failed to process " + target + " photo", e);
            toast("Failed to process photo. Please try gallery or retake.");
        }
    }

    private void setNfcPhotoBase64(String target, String base64) {
        if ("NID_FRONT".equals(target)) nfcNidFrontBase64 = base64;
        else if ("NID_BACK".equals(target)) nfcNidBackBase64 = base64;
        else if ("STUDENT_FRONT".equals(target)) nfcStudentFrontBase64 = base64;
        else if ("STUDENT_BACK".equals(target)) nfcStudentBackBase64 = base64;
        else Log.w("NagarJatraPOS", "Unknown NFC photo target: " + target);
        Log.d("NagarJatraPOS", "Saved photo target=" + target + ", bytes=" + (base64 == null ? 0 : base64.length()));
    }

    private String photoTargetLabel(String target) {
        if ("NID_FRONT".equals(target)) return "NID front photo";
        if ("NID_BACK".equals(target)) return "NID back photo";
        if ("STUDENT_FRONT".equals(target)) return "Student ID front photo";
        if ("STUDENT_BACK".equals(target)) return "Student ID back photo";
        return "Photo";
    }

    private void resetNfcPhotoState() {
        nfcPhotoTarget = "";
        nfcNidFrontBase64 = "";
        nfcNidBackBase64 = "";
        nfcStudentFrontBase64 = "";
        nfcStudentBackBase64 = "";
        activeNfcPhotoStatus = null;
        activeNfcImagePreview = null;
        pendingCameraImageUri = null;
        pendingCameraPhotoTarget = "";
        pendingCameraImagePreview = null;
        pendingCameraPhotoStatus = null;
        pendingGalleryPhotoTarget = "";
        pendingGalleryImagePreview = null;
        pendingGalleryPhotoStatus = null;
    }

    private void registerNfcCard(NfcRegisterRequest req) {
        if (req.cardUID == null || req.cardUID.isEmpty()) { toast("Tap card first"); return; }
        api().verifyNfcOtp(new OtpVerifyRequest(req.phone, req.otp)).enqueue(new Callback<ApiResponse<OtpInfo>>() {
            @Override public void onResponse(Call<ApiResponse<OtpInfo>> c, Response<ApiResponse<OtpInfo>> r) {
                if (!r.isSuccessful()) {
                    String msg = readError(r, "OTP failed");
                    if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                    toast(msg);
                    return;
                }
                api().registerNfcCard(req).enqueue(new Callback<ApiResponse<NfcCardInfo>>() {
                    @Override public void onResponse(Call<ApiResponse<NfcCardInfo>> c2, Response<ApiResponse<NfcCardInfo>> r2) {
                        if (r2.isSuccessful()) toast("NFC Registered");
                        else {
                            String msg = readError(r2, "Registration failed");
                            if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                            toast(msg);
                        }
                    }
                    @Override public void onFailure(Call<ApiResponse<NfcCardInfo>> c2, Throwable t) { toast("No network: " + t.getMessage()); }
                });
            }
            @Override public void onFailure(Call<ApiResponse<OtpInfo>> c, Throwable t) { toast("No network: " + t.getMessage()); }
        });
    }

    private String readError(Response<?> response, String fallback) {
        return ErrorUtil.readError(response, fallback);
    }

    private void showNfcRechargeDialog() {
        pendingCardUID = "";
        String id = binding.etPosDeviceId.getText().toString().trim();
        if (id.isEmpty() || id.startsWith("Auto") || id.startsWith("Requesting") || id.startsWith("Offline") || id.startsWith("No network") || id.startsWith("DEACTIVATED") || getSavedDeviceToken().isEmpty()) {
            showMessage("POS not ready", "This POS device is offline, deactivated, or has no valid token. Please reopen the app and try again.");
            return;
        }
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(18), dp(12), dp(18), dp(12));

        TextView status = makeDialogLabel(wrap, "Ready. Tap passenger NFC card now.");

        Button tapBtn = new Button(this);
        tapBtn.setText("Enable NFC Reader");
        wrap.addView(tapBtn);
        tapBtn.setOnClickListener(v -> startWaitingForNfc(status, NFC_PURPOSE_RECHARGE));

        EditText amount = makeDialogInput(wrap, "Recharge amount (BDT) *");
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        Button rechargeBtn = new Button(this);
        rechargeBtn.setText("Recharge Card");
        wrap.addView(rechargeBtn);

        startWaitingForNfc(status, NFC_PURPOSE_RECHARGE);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("NFC Card Recharge")
                .setView(wrap)
                .setNegativeButton("Close", null)
                .create();

        rechargeBtn.setOnClickListener(v -> {
            if (pendingCardUID == null || pendingCardUID.trim().isEmpty()) {
                showMessage("Card required", "No NFC card detected. Please tap the passenger card first.");
                startWaitingForNfc(status, NFC_PURPOSE_RECHARGE);
                return;
            }
            int amt = 0;
            try { amt = Integer.parseInt(amount.getText().toString().trim()); } catch(Exception ignored) {}
            if (amt <= 0) {
                showMessage("Invalid amount", "Please enter a recharge amount greater than 0.");
                return;
            }
            final int rechargeAmount = amt;
            rechargeBtn.setEnabled(false);
            rechargeBtn.setText("Recharging...");
            final String uid = pendingCardUID.trim().toUpperCase();
            api().rechargeNfcCard(new NfcRechargeRequest(uid, rechargeAmount, id)).enqueue(new Callback<ApiResponse<NfcCardInfo>>() {
                @Override public void onResponse(Call<ApiResponse<NfcCardInfo>> c, Response<ApiResponse<NfcCardInfo>> r) {
                    rechargeBtn.setEnabled(true);
                    rechargeBtn.setText("Recharge Card");
                    if (r.isSuccessful() && r.body() != null && r.body().success) {
                        int newBalance = r.body().data != null ? r.body().data.balance : 0;
                        showMessage("Recharge successful", "Card UID: " + uid + "\nAmount: " + rechargeAmount + " BDT\nNew balance: " + newBalance + " BDT");
                        pendingCardUID = "";
                        status.setText("Recharge complete. Tap another card if needed.");
                        amount.setText("");
                    } else {
                        String msg = r.body() != null && r.body().message != null ? r.body().message : readError(r, "Recharge failed (HTTP " + r.code() + ")");
                        if (ErrorUtil.containsDeactivation(msg)) showDeviceDeactivated();
                        showMessage("Recharge failed", msg);
                    }
                }
                @Override public void onFailure(Call<ApiResponse<NfcCardInfo>> c, Throwable t) {
                    rechargeBtn.setEnabled(true);
                    rechargeBtn.setText("Recharge Card");
                    showMessage("No network", t.getMessage());
                }
            });
        });

        dialog.setOnDismissListener(d -> pendingNfcStatusView = null);
        dialog.show();
    }

    private int dp(int px) { return (int) (px * getResources().getDisplayMetrics().density); }

    private void showMessage(String title, String message) {
        if (isFinishing()) return;
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
