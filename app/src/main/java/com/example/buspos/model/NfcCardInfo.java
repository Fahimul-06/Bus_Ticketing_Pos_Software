package com.example.buspos.model;

import com.google.gson.annotations.SerializedName;

public class NfcCardInfo {
    @SerializedName(value = "passengerId", alternate = "passenger_id")
    public Object passengerId;
    
    @SerializedName("name")
    public String name;
    
    @SerializedName("phone")
    public String phone;
    
    @SerializedName(value = "passengerType", alternate = "passenger_type")
    public String passengerType;
    
    @SerializedName(value = "cardUID", alternate = "card_uid")
    public String cardUID;
    
    @SerializedName(value = "cardNumber", alternate = "card_number")
    public String cardNumber;
    
    @SerializedName("status")
    public String status;
    
    @SerializedName("balance")
    public int balance;
    
    @SerializedName(value = "fareDiscountPercent", alternate = "fare_discount_percent")
    public int fareDiscountPercent;
}
