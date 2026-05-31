package com.example.buspos.ui;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.util.Base64;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;

import com.example.buspos.api.ApiClient;
import com.example.buspos.api.ApiService;
import com.example.buspos.api.ErrorUtil;
import com.example.buspos.databinding.ActivityTicketSellBinding;
import com.example.buspos.model.ApiResponse;
import com.example.buspos.model.RoutePair;
import com.example.buspos.model.Stop;
import com.example.buspos.model.Ticket;
import com.example.buspos.model.TicketRequest;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class TicketSellActivity extends AppCompatActivity {
    private ActivityTicketSellBinding binding;
    private final List<String> routes = new ArrayList<>();
    private ArrayAdapter<String> fromAdapter;
    private ArrayAdapter<String> toAdapter;
    private String assignedStopName = "";
    private String capturedStudentIdBase64 = "";
    private Uri pendingCameraImageUri;

    private final ActivityResultLauncher<Uri> cameraLauncher = registerForActivityResult(
            new ActivityResultContracts.TakePicture(),
            success -> {
                if (success && pendingCameraImageUri != null) {
                    handleStudentIdImageUri(pendingCameraImageUri);
                } else {
                    toast("Photo was not captured. You can choose from gallery instead.");
                }
            }
    );

    private final ActivityResultLauncher<String> galleryLauncher = registerForActivityResult(
            new ActivityResultContracts.GetContent(),
            uri -> {
                if (uri != null) handleStudentIdImageUri(uri);
                else toast("No photo selected");
            }
    );

    private final ActivityResultLauncher<String> cameraPermissionLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestPermission(),
            granted -> {
                if (granted) openStudentCameraAfterPermission();
                else {
                    toast("Camera permission denied. Choose photo from gallery.");
                    galleryLauncher.launch("image/*");
                }
            }
    );

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityTicketSellBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        fromAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, routes);
        fromAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spFrom.setAdapter(fromAdapter);

        toAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, routes);
        toAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        binding.spTo.setAdapter(toAdapter);

        assignedStopName = getSharedPreferences("bus_pos_prefs", MODE_PRIVATE).getString("assigned_stop_name", "");
        if (assignedStopName == null) assignedStopName = "";
        assignedStopName = assignedStopName.trim();
        loadRoutes();

        binding.spFrom.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { updateFare(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });

        binding.spTo.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) { updateFare(); }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });

        binding.cbStudentFare.setOnCheckedChangeListener((v, checked) -> {
            binding.studentPhotoSection.setVisibility(checked ? View.VISIBLE : View.GONE);
            binding.tvStudentHint.setText(checked ? "Student half fare selected. Student code required." : "Normal fare is selected.");
            updateFare();
        });

        binding.btnReloadStops.setOnClickListener(v -> loadRoutes());
        binding.btnTakeStudentIdPhoto.setOnClickListener(v -> captureStudentIdPhoto());
        binding.btnGenerate.setOnClickListener(v -> generateTicket());
    }

    private void loadRoutes() {
        api().getStops().enqueue(new Callback<ApiResponse<List<Stop>>>() {
            @Override public void onResponse(Call<ApiResponse<List<Stop>>> call, Response<ApiResponse<List<Stop>>> r) {
                if (r.isSuccessful() && r.body() != null) {
                    routes.clear();
                    for (Stop s : r.body().data) {
                        if (s != null && s.name != null && !s.name.trim().isEmpty()) routes.add(s.name.trim());
                    }
                    if (!assignedStopName.isEmpty() && routes.remove(assignedStopName)) {
                        routes.add(0, assignedStopName);
                    }
                    fromAdapter.notifyDataSetChanged();
                    toAdapter.notifyDataSetChanged();
                    if (!assignedStopName.isEmpty() && routes.contains(assignedStopName)) {
                        binding.spFrom.setSelection(routes.indexOf(assignedStopName));
                    }
                }
            }
            @Override public void onFailure(Call<ApiResponse<List<Stop>>> call, Throwable t) { toast("No network: " + t.getMessage()); }
        });
    }

    private void updateFare() {
        String from = (String) binding.spFrom.getSelectedItem();
        String to = (String) binding.spTo.getSelectedItem();
        if (from == null || to == null || from.equals(to)) {
            binding.tvFare.setText("Fare: --");
            binding.tvDistance.setText("Distance: --");
            return;
        }

        api().getFare(from, to).enqueue(new Callback<ApiResponse<RoutePair>>() {
            @Override public void onResponse(Call<ApiResponse<RoutePair>> call, Response<ApiResponse<RoutePair>> res) {
                if (res.isSuccessful() && res.body() != null) {
                    RoutePair r = res.body().data;
                    int f = binding.cbStudentFare.isChecked() ? (int) Math.ceil(r.fare / 2.0) : r.fare;
                    binding.tvFare.setText("Fare: " + f + " BDT");
                    binding.tvDistance.setText("Distance: " + r.distanceKm + " km");
                }
            }
            @Override public void onFailure(Call<ApiResponse<RoutePair>> call, Throwable t) { binding.tvFare.setText("Fare: no network"); }
        });
    }

    private String normalizeStudentCodeForApi(String rawCode) {
        if (rawCode == null) return "";
        String code = rawCode.trim().toUpperCase().replaceAll("\\s+", "");
        if (code.isEmpty()) return "";
        // Counter boy can type only NSU-01234 / AIUB-01234.
        // If STU- is accidentally typed, keep it valid and avoid double prefix.
        if (code.startsWith("STU-")) return code;
        return "STU-" + code;
    }

    private void generateTicket() {
        String from = (String) binding.spFrom.getSelectedItem();
        String to = (String) binding.spTo.getSelectedItem();
        android.content.SharedPreferences prefs = getSharedPreferences("bus_pos_prefs", MODE_PRIVATE);
        String posId = prefs.getString("pos_device_id", "");
        String token = prefs.getString("device_token", "");
        
        if (from == null || to == null) { toast("Please select stoppages"); return; }
        if (posId.isEmpty() || token.isEmpty() || posId.contains("registering")) { toast("POS not registered/authenticated"); return; }
        
        boolean isStudent = binding.cbStudentFare.isChecked();
        String studentCode = binding.etStudentCode.getText() != null ? binding.etStudentCode.getText().toString().trim().toUpperCase() : "";
        if (isStudent) {
            studentCode = normalizeStudentCodeForApi(studentCode);
            if (studentCode.isEmpty()) {
                toast("Student code is required for half fare. Type like NSU-01234");
                return;
            }
        }

        binding.btnGenerate.setEnabled(false);
        binding.btnGenerate.setText("Generating...");
        
        api().createTicket(new TicketRequest(from, to, posId, isStudent, capturedStudentIdBase64, studentCode)).enqueue(new Callback<ApiResponse<Ticket>>() {
            @Override public void onResponse(Call<ApiResponse<Ticket>> c, Response<ApiResponse<Ticket>> r) {
                binding.btnGenerate.setEnabled(true);
                binding.btnGenerate.setText("Generate QR Ticket");
                if (r.isSuccessful() && r.body() != null && r.body().data != null) {
                    Ticket t = r.body().data;
                    Intent i = new Intent(TicketSellActivity.this, TicketPreviewActivity.class);
                    i.putExtra("ticketCode", t.ticketCode); i.putExtra("from", t.from); i.putExtra("to", t.to);
                    i.putExtra("fare", t.fare); i.putExtra("isStudent", t.isStudent); i.putExtra("payload", t.qrPayload);
                    i.putExtra("posId", posId);
                    i.putExtra("generatedAt", t.generatedAt);
                    i.putExtra("expiresAt", t.expiresAt);
                    i.putExtra("distance", t.distanceKm);
                    i.putExtra("originalFare", t.originalFare);
                    if (t.busCompanies != null && !t.busCompanies.isEmpty()) {
                        i.putExtra("companies", TextUtils.join(", ", t.busCompanies));
                    }
                    startActivity(i);
                } else {
                    String msg = ErrorUtil.readError(r, r.body() != null ? r.body().message : "Server error");
                    toast(ErrorUtil.containsDeactivation(msg) ? ErrorUtil.DEVICE_DEACTIVATED_MESSAGE : "Failed to generate ticket: " + msg);
                    if (ErrorUtil.containsDeactivation(msg)) finish();
                }
            }
            @Override public void onFailure(Call<ApiResponse<Ticket>> c, Throwable t) {
                binding.btnGenerate.setEnabled(true);
                binding.btnGenerate.setText("Generate QR Ticket");
                toast("No network: " + t.getMessage());
            }
        });
    }

    private void captureStudentIdPhoto() {
        new AlertDialog.Builder(this)
                .setTitle("Add Student ID Photo")
                .setItems(new CharSequence[]{"Take photo with camera", "Choose from gallery"}, (dialog, which) -> {
                    if (which == 0) openStudentCamera();
                    else galleryLauncher.launch("image/*");
                })
                .show();
    }

    private void openStudentCamera() {
        if (Build.VERSION.SDK_INT >= 23 && ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA);
            return;
        }
        openStudentCameraAfterPermission();
    }

    private void openStudentCameraAfterPermission() {
        try {
            File imageFile = File.createTempFile("student_", ".jpg", getCacheDir());
            pendingCameraImageUri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", imageFile);
            cameraLauncher.launch(pendingCameraImageUri);
        } catch (Exception e) {
            toast("Camera error. Please choose photo from gallery.");
            galleryLauncher.launch("image/*");
        }
    }

    private void handleStudentIdImageUri(Uri uri) {
        new Thread(() -> {
            try {
                Bitmap bitmap;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    bitmap = BitmapFactory.decodeStream(in);
                }
                if (bitmap != null) {
                    // Resize to avoid huge payload
                    Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 800, (int)(800 * ((float)bitmap.getHeight()/bitmap.getWidth())), true);
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    scaled.compress(Bitmap.CompressFormat.JPEG, 70, out);
                    capturedStudentIdBase64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
                    runOnUiThread(() -> {
                        binding.ivStudentIdPreview.setImageBitmap(scaled);
                        binding.tvStudentPhotoStatus.setText("Photo added");
                    });
                }
            } catch (Exception e) { runOnUiThread(() -> toast("Failed to process image")); }
        }).start();
    }

    private ApiService api() {
        android.content.SharedPreferences prefs = getSharedPreferences("bus_pos_prefs", MODE_PRIVATE);
        String url = prefs.getString("server_url", "https://nagarjatrav1.onrender.com/");
        String token = prefs.getString("device_token", "");
        return ApiClient.getApiService(url, token);
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
