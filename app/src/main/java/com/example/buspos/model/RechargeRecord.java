package com.example.buspos.model;

import com.google.gson.annotations.SerializedName;

public class RechargeRecord {
    @SerializedName(value = "cardUID", alternate = {"card_uid", "card_id", "uid"})
    public String cardUID;

    @SerializedName(value = "amount", alternate = {"recharge_amount", "amt"})
    public int amount;

    @SerializedName(value = "createdAt", alternate = {"created_at", "recharge_date", "timestamp"})
    public String createdAt;
}
