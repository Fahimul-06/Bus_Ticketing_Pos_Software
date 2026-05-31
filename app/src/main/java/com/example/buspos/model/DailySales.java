package com.example.buspos.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class DailySales {
    @SerializedName(value = "count", alternate = {"ticket_count", "total_tickets"})
    public int count;

    @SerializedName(value = "totalFare", alternate = {"total_fare", "total_revenue"})
    public int totalFare;

    @SerializedName("tickets")
    public List<Ticket> tickets;
    
    @SerializedName(value = "rechargeCount", alternate = {"recharge_count"})
    public int rechargeCount;

    @SerializedName(value = "totalRechargeAmount", alternate = {"total_recharge_amount", "total_recharge"})
    public int totalRechargeAmount;

    @SerializedName(value = "recharges", alternate = {"recharge_records", "recharge_transactions"})
    public List<RechargeRecord> recharges;
}
