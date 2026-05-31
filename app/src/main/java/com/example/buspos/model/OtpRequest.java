package com.example.buspos.model;

public class OtpRequest {
    public String name;
    public String phone;
    public String nidNumber;
    public String birthDate;
    public String nidFrontImageBase64;
    public String nidBackImageBase64;
    public boolean isStudent;
    public String institutionName;
    public String institutionIdFrontImageBase64;
    public String institutionIdBackImageBase64;
    public String className;
    public String idCardExpirationDate;

    public OtpRequest(String phone) {
        this.phone = phone;
    }
}
