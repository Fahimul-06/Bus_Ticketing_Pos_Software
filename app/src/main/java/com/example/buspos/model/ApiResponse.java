package com.example.buspos.model;

import com.google.gson.annotations.SerializedName;

public class ApiResponse<T> {
    @SerializedName(value = "success", alternate = {"status", "ok"})
    public boolean success;

    @SerializedName(value = "message", alternate = {"msg", "error", "error_message"})
    public String message;

    @SerializedName(value = "code", alternate = {"errorCode"})
    public String code;

    @SerializedName("data")
    public T data;
}
