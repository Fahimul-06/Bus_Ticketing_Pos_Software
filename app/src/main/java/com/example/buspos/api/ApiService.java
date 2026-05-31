package com.example.buspos.api;
import com.example.buspos.model.*;
import java.util.List;
import retrofit2.Call;
import retrofit2.http.*;

public interface ApiService {
    @GET("api/master/stops") Call<ApiResponse<List<Stop>>> getStops();
    @GET("api/master/fare") Call<ApiResponse<RoutePair>> getFare(@Query("from") String from, @Query("to") String to);
    @POST("api/tickets") Call<ApiResponse<Ticket>> createTicket(@Body TicketRequest request);
    @POST("api/devices/register") Call<ApiResponse<DeviceInfo>> registerDevice(@Body DeviceRegisterRequest request);
    @GET("api/devices/me") Call<ApiResponse<DeviceInfo>> getMyDevice();
    @GET("api/tickets/daily-sales") Call<ApiResponse<DailySales>> getDailySales(@Query("posDeviceId") String posDeviceId);
    @POST("api/pos/otp/send") Call<ApiResponse<OtpInfo>> sendNfcOtp(@Body OtpRequest request);
    @POST("api/pos/otp/verify") Call<ApiResponse<OtpInfo>> verifyNfcOtp(@Body OtpVerifyRequest request);
    @GET("api/pos/nfc/card/check") Call<ApiResponse<OfficeNfcCardInfo>> checkOfficeNfcCard(@Query("cardUID") String cardUID);
    @POST("api/pos/nfc/register") Call<ApiResponse<NfcCardInfo>> registerNfcCard(@Body NfcRegisterRequest request);
    @POST("api/nfc/recharge") Call<ApiResponse<NfcCardInfo>> rechargeNfcCard(@Body NfcRechargeRequest request);
}
