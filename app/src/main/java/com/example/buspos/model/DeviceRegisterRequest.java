package com.example.buspos.model;

public class DeviceRegisterRequest {
    public String appType;
    public String androidId;
    public String manufacturer;
    public String model;
    public String brand;
    public String appVersion;

    public DeviceRegisterRequest(String appType, String androidId, String manufacturer, String model, String brand, String appVersion) {
        this.appType = appType;
        this.androidId = androidId;
        this.manufacturer = manufacturer;
        this.model = model;
        this.brand = brand;
        this.appVersion = appVersion;
    }
}
