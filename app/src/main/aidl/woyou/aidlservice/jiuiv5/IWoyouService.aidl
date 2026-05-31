package woyou.aidlservice.jiuiv5;

import woyou.aidlservice.jiuiv5.ICallback;

interface IWoyouService {
    void printerInit(ICallback callback);
    void lineWrap(int line, ICallback callback);
    void setAlignment(int alignment, ICallback callback);
    void printText(String text, ICallback callback);
    void printBitmap(in android.graphics.Bitmap bitmap, ICallback callback);
    void printQRCode(String data, int modulesize, int errorlevel, ICallback callback);
    void sendRAWData(in byte[] data, ICallback callback);
}
