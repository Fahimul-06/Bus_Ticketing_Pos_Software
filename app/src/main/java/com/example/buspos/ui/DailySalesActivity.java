package com.example.buspos.ui;

import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.buspos.api.ApiClient;
import com.example.buspos.api.ErrorUtil;
import com.example.buspos.databinding.ActivityDailySalesBinding;
import com.example.buspos.databinding.ItemRechargeReportBinding;
import com.example.buspos.databinding.ItemTicketReportBinding;
import com.example.buspos.model.ApiResponse;
import com.example.buspos.model.DailySales;
import com.example.buspos.model.RechargeRecord;
import com.example.buspos.model.Ticket;

import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;

public class DailySalesActivity extends AppCompatActivity {
    private ActivityDailySalesBinding binding;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityDailySalesBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Daily Sales Report");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        binding.btnRefresh.setOnClickListener(v -> loadReport());
        loadReport();
    }

    @Override
    public boolean onSupportNavigateUp() {
        finish();
        return true;
    }

    private void loadReport() {
        String posId = getSharedPreferences("bus_pos_prefs", MODE_PRIVATE).getString("pos_device_id", "");
        String url = getSharedPreferences("bus_pos_prefs", MODE_PRIVATE).getString("server_url", "https://nagarjatrav1.onrender.com/");

        if (posId.isEmpty()) {
            toast("POS ID not found. Register device first.");
            return;
        }

        ApiClient.getApiService(url, getSharedPreferences("bus_pos_prefs", MODE_PRIVATE).getString("device_token", "")).getDailySales(posId).enqueue(new Callback<ApiResponse<DailySales>>() {
            @Override
            public void onResponse(Call<ApiResponse<DailySales>> call, Response<ApiResponse<DailySales>> response) {
                if (response.isSuccessful() && response.body() != null && response.body().data != null) {
                    updateUi(response.body().data);
                } else {
                    String msg = ErrorUtil.readError(response, "Failed to load report");
                    toast(ErrorUtil.containsDeactivation(msg) ? ErrorUtil.DEVICE_DEACTIVATED_MESSAGE : msg);
                }
            }

            @Override
            public void onFailure(Call<ApiResponse<DailySales>> call, Throwable t) {
                toast("No network: " + t.getMessage());
            }
        });
    }

    private void updateUi(DailySales data) {
        // Handle cases where summary fields might be missing but list is present
        int tCount = data.count;
        int tTotal = data.totalFare;
        if (tCount <= 0 && data.tickets != null && !data.tickets.isEmpty()) tCount = data.tickets.size();
        if (tTotal <= 0 && data.tickets != null && !data.tickets.isEmpty()) {
            for (Ticket t : data.tickets) tTotal += t.fare;
        }

        int rCount = data.rechargeCount;
        int rTotal = data.totalRechargeAmount;
        if (rCount <= 0 && data.recharges != null && !data.recharges.isEmpty()) rCount = data.recharges.size();
        if (rTotal <= 0 && data.recharges != null && !data.recharges.isEmpty()) {
            for (RechargeRecord r : data.recharges) rTotal += r.amount;
        }

        // Ticket Sales Summary
        binding.tvTicketCount.setText(String.valueOf(tCount));
        binding.tvTicketTotal.setText(tTotal + " BDT");
        
        // NFC Recharge Summary
        binding.tvRechargeCount.setText(String.valueOf(rCount));
        binding.tvRechargeTotal.setText(rTotal + " BDT");

        // Populate Ticket Transactions
        binding.llTicketsContainer.removeAllViews();
        if (data.tickets != null && !data.tickets.isEmpty()) {
            for (Ticket t : data.tickets) {
                ItemTicketReportBinding itemBinding = ItemTicketReportBinding.inflate(getLayoutInflater(), binding.llTicketsContainer, false);
                itemBinding.tvRoute.setText(t.from + " -> " + t.to);
                itemBinding.tvAmount.setText(t.fare + " BDT");
                itemBinding.tvTime.setText(formatTime(t.generatedAt));
                binding.llTicketsContainer.addView(itemBinding.getRoot());
            }
        } else {
            addEmptyView(binding.llTicketsContainer, "No tickets sold today");
        }

        // Populate Recharge Transactions
        binding.llRechargesContainer.removeAllViews();
        if (data.recharges != null && !data.recharges.isEmpty()) {
            for (RechargeRecord r : data.recharges) {
                ItemRechargeReportBinding itemBinding = ItemRechargeReportBinding.inflate(getLayoutInflater(), binding.llRechargesContainer, false);
                itemBinding.tvCardUid.setText("Card: " + r.cardUID);
                itemBinding.tvAmount.setText("+ " + r.amount + " BDT");
                itemBinding.tvTime.setText(formatTime(r.createdAt));
                binding.llRechargesContainer.addView(itemBinding.getRoot());
            }
        } else {
            addEmptyView(binding.llRechargesContainer, "No recharges today");
        }
    }

    private String formatTime(String dateStr) {
        if (dateStr == null || dateStr.length() < 16) return dateStr;
        try {
            // Very basic extraction of HH:mm from typical ISO-like strings
            return dateStr.substring(11, 16);
        } catch (Exception e) {
            return dateStr;
        }
    }

    private void addEmptyView(android.widget.LinearLayout container, String message) {
        android.widget.TextView tv = new android.widget.TextView(this);
        tv.setText(message);
        tv.setPadding(0, dp(10), 0, dp(10));
        tv.setTextColor(androidx.core.content.ContextCompat.getColor(this, com.example.buspos.R.color.text_secondary));
        tv.setGravity(android.view.Gravity.CENTER);
        container.addView(tv);
    }

    private int dp(int px) {
        return (int) (px * getResources().getDisplayMetrics().density);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }
}
