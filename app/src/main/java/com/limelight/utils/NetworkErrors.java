package com.limelight.utils;

import android.content.Context;

import com.limelight.LimeLog;
import com.limelight.R;
import com.limelight.nvstream.http.HostHttpResponseException;

import org.xmlpull.v1.XmlPullParserException;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;

import javax.net.ssl.SSLException;

/** Says in plain words why a request to a PC failed. */
public final class NetworkErrors {
    private NetworkErrors() {}

    /** The detail, which only helps who looks for the cause, goes to the log. */
    public static String explain(Context context, String what, Exception e) {
        LimeLog.warning(what + " failed: " + e);
        return explain(context, e);
    }

    static String explain(Context context, Exception e) {
        if (e instanceof HostHttpResponseException) {
            int code = ((HostHttpResponseException) e).getErrorCode();
            switch (code) {
                case 599: return context.getString(R.string.screens_error_other_device);
                case 401: return context.getString(R.string.screens_error_not_paired);
                case 403: return context.getString(R.string.screens_error_not_allowed);
                default: return context.getString(R.string.screens_error_refused, code);
            }
        }
        if (e instanceof UnknownHostException) {
            return context.getString(R.string.screens_error_not_found);
        }
        // Includes SocketTimeoutException
        if (e instanceof InterruptedIOException) {
            return context.getString(R.string.screens_error_no_answer);
        }
        if (e instanceof ConnectException || e instanceof NoRouteToHostException) {
            return context.getString(R.string.screens_error_unreachable);
        }
        if (e instanceof SSLException) {
            return context.getString(R.string.screens_error_not_secure);
        }
        // The PC doesn't know this address
        if (e instanceof FileNotFoundException || e instanceof XmlPullParserException) {
            return context.getString(R.string.screens_error_not_understood);
        }
        return context.getString(e instanceof IOException ? R.string.screens_error_broken_off : R.string.screens_error_unknown);
    }
}
