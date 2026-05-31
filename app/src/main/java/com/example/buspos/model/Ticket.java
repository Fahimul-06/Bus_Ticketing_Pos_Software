package com.example.buspos.model;
import java.util.List;
public class Ticket {
    public String ticketCode;
    public String from;
    public String to;
    public double distanceKm;
    public int originalFare;
    public int fare;
    public boolean isStudent;
    public String studentIdCardImageBase64;
    public List<String> busCompanies;
    public String qrImageDataUrl;
    public String qrPayload;
    public String generatedAt;
    public String expiresAt;
    public String posId;
}
