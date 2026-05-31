package com.example.buspos.model;

import com.google.gson.annotations.SerializedName;

public class NfcRechargeRequest {
    @SerializedName(value = "cardUID", alternate = {"card_uid", "card_number", "uid"})
    public String cardUID;
    
    @SerializedName("amount")
    public int amount;
    
    @SerializedName(value = "posDeviceId", alternate = {"pos_device_id", "pos_id", "deviceId"})
    public String posDeviceId;

    public NfcRechargeRequest(String cardUID, int amount, String posDeviceId) {
        this.cardUID = cardUID; 
        this.amount = amount; 
        this.posDeviceId = posDeviceId;
    }
}
