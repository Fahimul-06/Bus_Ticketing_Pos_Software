package com.example.buspos.model;
public class OtpVerifyRequest {
    public String phone;
    public String otp;
    public OtpVerifyRequest(String phone, String otp) { this.phone = phone; this.otp = otp; }
}
