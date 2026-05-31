package com.example.buspos.printing;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.text.TextPaint;

import com.example.buspos.model.Ticket;

import java.util.ArrayList;
import java.util.List;

public class ReceiptRenderer {
    private static final int PAPER_WIDTH_58MM = 384;
    private static final int PAPER_WIDTH_80MM = 576;

    public static Bitmap renderReceipt(Context context, Ticket ticket, Bitmap qrBitmap, boolean wide80mm) {
        int width = wide80mm ? PAPER_WIDTH_80MM : PAPER_WIDTH_58MM;
        int padding = 16;
        int qrSize = width - (padding * 4);
        if (qrSize > 280) qrSize = 280;

        TextPaint titlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        titlePaint.setColor(Color.BLACK);
        titlePaint.setTextAlign(Paint.Align.CENTER);
        titlePaint.setTypeface(Typeface.create(Typeface.DEFAULT_BOLD, Typeface.BOLD));
        titlePaint.setTextSize(34f);

        TextPaint subtitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        subtitlePaint.setColor(Color.BLACK);
        subtitlePaint.setTextAlign(Paint.Align.CENTER);
        subtitlePaint.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.NORMAL));
        subtitlePaint.setTextSize(24f);

        TextPaint bodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        bodyPaint.setColor(Color.BLACK);
        bodyPaint.setTextSize(23f);

        TextPaint centeredBodyPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        centeredBodyPaint.setColor(Color.BLACK);
        centeredBodyPaint.setTextAlign(Paint.Align.CENTER);
        centeredBodyPaint.setTextSize(23f);

        TextPaint smallPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        smallPaint.setColor(Color.BLACK);
        smallPaint.setTextSize(20f);

        List<String> infoLines = new ArrayList<>();
        if (ticket.isStudent) {
            infoLines.add("Type: Student Half Fare");
            infoLines.add("Original Fare: " + ticket.originalFare + " BDT");
        } else {
            infoLines.add("Type: Regular");
        }
        if (ticket.busCompanies != null && !ticket.busCompanies.isEmpty()) {
            infoLines.add("Bus: " + join(ticket.busCompanies));
        }
        infoLines.add(line());

        List<String> footerLines = new ArrayList<>();
        footerLines.add("Code: " + safe(ticket.ticketCode));
        if (ticket.posId != null && !ticket.posId.isEmpty()) {
            footerLines.add("POS ID: " + ticket.posId);
        }
        footerLines.add("Generated: " + safe(ticket.generatedAt));
        footerLines.add("Rule: Valid for 6 hours if not scanned");

        int bodyLineHeight = 34;
        int headerHeight = 110; 
        
        int totalInfoLinesCount = 0;
        for (String s : infoLines) {
            totalInfoLinesCount += wrapLine(s, width - (padding * 2), bodyPaint).size();
        }

        int totalFooterLinesCount = 0;
        for (String s : footerLines) {
            totalFooterLinesCount += wrapLine(s, width - (padding * 2), bodyPaint).size();
        }

        // Height calculation: padding + header + 2 side-by-side lines + info lines + centered "Scan QR" label + QR Code + footer lines + "Thank you"
        int qrSectionHeight = 40 + qrSize + 20; 
        int height = padding + headerHeight + 12 + (2 * bodyLineHeight) + (totalInfoLinesCount * bodyLineHeight) + qrSectionHeight + (totalFooterLinesCount * bodyLineHeight) + 80;
        
        Bitmap bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Color.WHITE);

        int y = padding + 45;
        String titleText = "Nagar Jatra";
        
        int logoResId = context.getResources().getIdentifier("logo_nagar_jatra", "drawable", context.getPackageName());
        if (logoResId != 0) {
            Bitmap logo = BitmapFactory.decodeResource(context.getResources(), logoResId);
            if (logo != null) {
                int logoH = 60;
                int logoW = (int) (logo.getWidth() * ((float) logoH / logo.getHeight()));
                Bitmap scaledLogo = Bitmap.createScaledBitmap(logo, logoW, logoH, true);
                
                float textW = titlePaint.measureText(titleText);
                float gap = 15;
                float startX = (width - (logoW + gap + textW)) / 2f;
                
                canvas.drawBitmap(scaledLogo, startX, y - 48, null);
                titlePaint.setTextAlign(Paint.Align.LEFT);
                canvas.drawText(titleText, startX + logoW + gap, y, titlePaint);
                titlePaint.setTextAlign(Paint.Align.CENTER); // Reset
            } else {
                canvas.drawText(titleText, width / 2f, y, titlePaint);
            }
        } else {
            canvas.drawText(titleText, width / 2f, y, titlePaint);
        }

        y += 40;
        canvas.drawText("smart jatra | Smart Ticketing", width / 2f, y, subtitlePaint);
        y += 20;

        // Side by side: From and To
        canvas.drawText("From: " + safe(ticket.from), padding, y + bodyPaint.getTextSize(), bodyPaint);
        String toText = "To: " + safe(ticket.to);
        float toWidth = bodyPaint.measureText(toText);
        canvas.drawText(toText, width - padding - toWidth, y + bodyPaint.getTextSize(), bodyPaint);
        y += bodyLineHeight;

        // Side by side: Fare and Distance
        canvas.drawText("Fare: " + ticket.fare + " BDT", padding, y + bodyPaint.getTextSize(), bodyPaint);
        String distText = "Dist: " + trimDouble(ticket.distanceKm) + " km";
        float distWidth = bodyPaint.measureText(distText);
        canvas.drawText(distText, width - padding - distWidth, y + bodyPaint.getTextSize(), bodyPaint);
        y += bodyLineHeight;

        // Draw remaining Ticket Info
        for (String raw : infoLines) {
            List<String> wrapped = wrapLine(raw, width - (padding * 2), bodyPaint);
            for (String part : wrapped) {
                canvas.drawText(part, padding, y + bodyPaint.getTextSize(), bodyPaint);
                y += bodyLineHeight;
            }
        }

        // QR Code Section - CENTERED IN MIDDLE
        y += 10;
        canvas.drawText("Scan QR Below", width / 2f, y + centeredBodyPaint.getTextSize(), centeredBodyPaint);
        y += bodyLineHeight + 10;

        if (qrBitmap != null) {
            Bitmap scaled = Bitmap.createScaledBitmap(qrBitmap, qrSize, qrSize, true);
            float left = (width - qrSize) / 2f; // Horizontal Center
            canvas.drawBitmap(scaled, left, y, null);
            y += qrSize + 30;
        }

        // Draw Footer Details (Left Aligned)
        for (String raw : footerLines) {
            List<String> wrapped = wrapLine(raw, width - (padding * 2), bodyPaint);
            for (String part : wrapped) {
                canvas.drawText(part, padding, y + bodyPaint.getTextSize(), bodyPaint);
                y += bodyLineHeight;
            }
        }

        y += 20;
        canvas.drawText("Thank you", width / 2f, y + titlePaint.getTextSize(), titlePaint);
        return bitmap;
    }

    private static String line() { return "--------------------------------"; }
    private static String safe(String s) { return s == null ? "" : s; }

    private static String trimDouble(double v) {
        if (Math.floor(v) == v) return String.valueOf((int) v);
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private static String join(List<String> items) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(", ");
            sb.append(items.get(i));
        }
        return sb.toString();
    }

    private static List<String> wrapLine(String text, float maxWidth, TextPaint paint) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            out.add("");
            return out;
        }
        String[] words = text.split(" ");
        StringBuilder current = new StringBuilder();
        for (String w : words) {
            String candidate = current.length() == 0 ? w : current + " " + w;
            if (paint.measureText(candidate) <= maxWidth) {
                current.setLength(0);
                current.append(candidate);
            } else {
                if (current.length() > 0) out.add(current.toString());
                current.setLength(0);
                current.append(w);
            }
        }
        if (current.length() > 0) out.add(current.toString());
        return out;
    }
}
