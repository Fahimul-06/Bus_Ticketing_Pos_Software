package com.example.buspos.model;
public class TicketRequest {
    public String from;
    public String to;
    public String posDeviceId;
    public boolean isStudent;
    public String studentIdCardImageBase64;
    public String studentCode;

    public TicketRequest(String from, String to, String posDeviceId, boolean isStudent, String studentIdCardImageBase64, String studentCode) {
        this.from = from;
        this.to = to;
        this.posDeviceId = posDeviceId;
        this.isStudent = isStudent;
        this.studentIdCardImageBase64 = studentIdCardImageBase64;
        this.studentCode = studentCode;
    }
}
