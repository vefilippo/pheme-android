package com.limelight.phonekeyboard;

import android.app.Activity;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import com.limelight.R;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.WindowDialog;

import java.util.EnumMap;
import java.util.Map;

/** TV dialog that shows a QR code a phone scans to pair with the phone keyboard. */
public final class PairPhoneDialog {
    private PairPhoneDialog() {}

    public static void show(Activity activity) {
        PhoneKeyboardService service = PhoneKeyboardService.get(activity);
        String url = service.startPairing();
        Window window = new Window(activity, url, service.lastStartFailed());
        // Every way out (button, back, activity finishing) lands here.
        window.setOnClosed(() -> endPairing(service));
        if (url != null) {
            service.setOnPairedListener(window::showPaired);
        }
        window.show();
        if (!window.isShowing()) {
            // The activity is on its way out
            endPairing(service);
        }
    }

    private static void endPairing(PhoneKeyboardService service) {
        service.setOnPairedListener(null);
        service.endPairing();
    }

    static final class Window extends WindowDialog {
        private final View qr;
        private final TextView status, address;

        /** @param url null if pairing isn't possible now */
        Window(Activity activity, @Nullable String url, boolean serverFailed) {
            super(activity, R.layout.op_pair_phone, activity.getString(R.string.phone_keyboard_title));
            QrView code = findViewById(R.id.op_pair_qr);
            qr = code;
            status = findViewById(R.id.op_pair_status);
            address = findViewById(R.id.op_pair_address);
            TextView tip = findViewById(R.id.op_pair_tip);
            arrange(activity.getResources().getConfiguration());
            code.setOnTurned(this::arrange);

            if (url == null) {
                qr.setVisibility(View.GONE);
                address.setVisibility(View.GONE);
                tip.setVisibility(View.GONE);
                status.setText(serverFailed ? R.string.phone_keyboard_server_failed : R.string.phone_keyboard_no_network);
            } else {
                code.setText(url);
                status.setText(R.string.phone_keyboard_scan);
                address.setText(url);
                tip.setText(activity.getString(R.string.phone_keyboard_ip_tip) + "\n\n" + activity.getString(R.string.phone_keyboard_apollo_tip));
            }

            View ok = findViewById(R.id.op_pair_ok);
            FocusOutline.apply(ok, R.drawable.op_focus_pill);
            ok.setOnClickListener(v -> dismiss());
            scrollFrom(ok, findViewById(R.id.op_pair_scroller));
            ok.requestFocus();
        }

        /** The code beside the text, or above it where there isn't the width. */
        private void arrange(Configuration screen) {
            boolean wide = screen.screenWidthDp >= 600;
            LinearLayout content = findViewById(R.id.op_pair_content);
            content.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
            View texts = findViewById(R.id.op_pair_scroller);
            LinearLayout.LayoutParams params = (LinearLayout.LayoutParams) texts.getLayoutParams();
            int gap = Math.round(20 * activity.getResources().getDisplayMetrics().density);
            params.width = wide ? 0 : LinearLayout.LayoutParams.MATCH_PARENT;
            params.setMarginStart(wide ? gap : 0);
            params.topMargin = wide ? 0 : gap;
            texts.setLayoutParams(params);
        }

        void showPaired() {
            qr.setVisibility(View.GONE);
            address.setVisibility(View.GONE);
            status.setText(R.string.phone_keyboard_paired);
        }
    }

    /** Black-on-white QR code with a quiet zone, exactly sizePx by sizePx. */
    public static Bitmap renderQr(String text, int sizePx) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.MARGIN, 4);
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);
        BitMatrix matrix;
        try {
            matrix = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, sizePx, sizePx, hints);
        } catch (WriterException e) {
            throw new IllegalArgumentException("Cannot encode QR code", e);
        }
        int w = matrix.getWidth(), h = matrix.getHeight();
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                pixels[y * w + x] = matrix.get(x, y) ? Color.BLACK : Color.WHITE;
            }
        }
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        bmp.setPixels(pixels, 0, w, 0, 0, w, h);
        return bmp;
    }
}
