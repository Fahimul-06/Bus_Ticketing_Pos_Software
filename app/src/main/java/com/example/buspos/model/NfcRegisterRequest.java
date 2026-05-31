package com.example.buspos.model;
public class NfcRegisterRequest {
    public String name, phone, otp, nidNumber, nidFrontImageBase64, nidBackImageBase64;
    public boolean isStudent;
    public String birthDate, institutionName, institutionIdFrontImageBase64, institutionIdBackImageBase64, className, idCardExpirationDate;
    public String posDeviceId;
    public String cardUID;
    public int initialBalance;
}
