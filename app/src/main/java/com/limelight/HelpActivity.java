package com.limelight;

import android.content.Context;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.webkit.SslErrorHandler;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.appcompat.app.AppCompatActivity;

import com.limelight.ui.kit.FocusOutline;
import com.limelight.utils.UiHelper;

/** Shows a web page about the app, on devices without a browser. */
public class HelpActivity extends AppCompatActivity {

    private WebView webView;
    private TextView titleView;
    private View busy, failedView;
    /** The page that is loading or on screen. */
    private String loading;
    private boolean failed;

    private boolean backCallbackRegistered;
    private OnBackInvokedCallback onBackInvokedCallback;

    /** The language belongs to the activity itself, so that no change of the device takes it away. */
    @Override
    protected void attachBaseContext(Context newBase) {
        applyOverrideConfiguration(UiHelper.languageOverride(newBase));
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            onBackInvokedCallback = new OnBackInvokedCallback() {
                @Override
                public void onBackInvoked() {
                    // We should always be able to go back because we unregister our callback
                    // when we can't go back. Nonetheless, we will still check anyway.
                    if (webView.canGoBack()) {
                        webView.goBack();
                    }
                }
            };
        }

        Uri page = getIntent().getData();
        if (page == null) {
            finish();
            return;
        }
        setContentView(R.layout.op_help);
        UiHelper.notifyOpossumPage(this);

        titleView = findViewById(R.id.op_help_title);
        titleView.setText(R.string.screens_help_title);
        busy = findViewById(R.id.op_help_busy);
        failedView = findViewById(R.id.op_help_failed);
        webView = findViewById(R.id.op_help_page);
        View again = findViewById(R.id.op_help_again);
        FocusOutline.apply(again, R.drawable.op_focus_pill);

        // These allow the user to zoom the page
        webView.getSettings().setBuiltInZoomControls(true);
        webView.getSettings().setDisplayZoomControls(false);

        // This sets the view to display the whole page by default
        webView.getSettings().setUseWideViewPort(true);
        webView.getSettings().setLoadWithOverviewMode(true);

        // This allows the links to places on the same page to work
        webView.getSettings().setJavaScriptEnabled(true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageStarted(WebView view, String url, Bitmap favicon) {
                loading = url;
                failed = false;
                busy.setVisibility(View.VISIBLE);
                refreshBackDispatchState();
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                busy.setVisibility(View.INVISIBLE);
                showPage(!failed);
                String title = view.getTitle();
                // A page without a title has its address there
                if (!failed && !TextUtils.isEmpty(title) && !title.contains("://")) {
                    titleView.setText(title);
                }
                refreshBackDispatchState();
            }

            /** For the page itself. On Android 6 and later the framework leaves out its pictures and scripts. */
            @Override
            @SuppressWarnings("deprecation")
            public void onReceivedError(WebView view, int errorCode, String description, String url) {
                LimeLog.warning("Help page: " + description + " " + url);
                fail();
            }

            @Override
            public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                handler.cancel();
                LimeLog.warning("Help page: " + error);
                if (error.getUrl() == null || error.getUrl().equals(loading)) {
                    fail();
                }
            }
        });

        again.setOnClickListener(v -> {
            showPage(true);
            webView.loadUrl(loading != null ? loading : page.toString());
        });
        webView.requestFocus();
        webView.loadUrl(page.toString());
    }

    private void fail() {
        failed = true;
        busy.setVisibility(View.INVISIBLE);
        showPage(false);
    }

    private void showPage(boolean page) {
        boolean wasPage = webView.getVisibility() == View.VISIBLE;
        if (wasPage == page) {
            return;
        }
        webView.setVisibility(page ? View.VISIBLE : View.GONE);
        failedView.setVisibility(page ? View.GONE : View.VISIBLE);
        (page ? webView : findViewById(R.id.op_help_again)).requestFocus();
    }

    private void refreshBackDispatchState() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (webView.canGoBack() && !backCallbackRegistered) {
                getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT, onBackInvokedCallback);
                backCallbackRegistered = true;
            }
            else if (!webView.canGoBack() && backCallbackRegistered) {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(onBackInvokedCallback);
                backCallbackRegistered = false;
            }
        }
    }

    @Override
    protected void onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (backCallbackRegistered) {
                getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(onBackInvokedCallback);
            }
        }

        super.onDestroy();
    }

    @Override
    // NOTE: This will NOT be called on Android 13+ with android:enableOnBackInvokedCallback="true"
    public void onBackPressed() {
        // Back goes back through the WebView history
        // until no more history remains
        if (webView != null && webView.canGoBack()) {
            webView.goBack();
        }
        else {
            super.onBackPressed();
        }
    }
}
