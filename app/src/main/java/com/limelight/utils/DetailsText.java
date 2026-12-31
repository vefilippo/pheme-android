package com.limelight.utils;

import android.content.Context;

import com.limelight.R;
import com.limelight.nvstream.http.ComputerDetails;
import com.limelight.nvstream.http.NvApp;
import com.limelight.nvstream.http.PairingManager;

/** What the Details windows of a PC and of a game say. What isn't known is left out. */
public final class DetailsText {
    private DetailsText() {
    }

    public static String of(Context context, ComputerDetails computer) {
        StringBuilder text = new StringBuilder();
        add(context, text, R.string.details_name, computer.name);
        add(context, text, R.string.details_state, context.getString(stateOf(computer)));
        if (computer.pairState != null) {
            add(context, text, R.string.details_paired, yesOrNo(context, computer.pairState == PairingManager.PairState.PAIRED));
        }
        if (computer.runningGameId != 0) {
            add(context, text, R.string.details_running, computer.runningGameId);
        }
        text.append('\n');
        add(context, text, R.string.details_address, computer.activeAddress);
        add(context, text, R.string.details_address_local, computer.localAddress);
        add(context, text, R.string.details_address_remote, computer.remoteAddress);
        add(context, text, R.string.details_address_ipv6, computer.ipv6Address);
        add(context, text, R.string.details_address_manual, computer.manualAddress);
        if (computer.httpsPort != 0) {
            text.append(context.getString(R.string.details_https_port, computer.httpsPort)).append('\n');
        }
        add(context, text, R.string.details_mac, computer.macAddress);
        add(context, text, R.string.details_id, computer.uuid);
        if (computer.permission >= 0) {
            text.append('\n').append(context.getString(R.string.details_permissions)).append('\n');
            permission(context, text, R.string.details_permission_controller, computer.permission, 0x00000100);
            permission(context, text, R.string.details_permission_touch, computer.permission, 0x00000200);
            permission(context, text, R.string.details_permission_pen, computer.permission, 0x00000400);
            permission(context, text, R.string.details_permission_mouse, computer.permission, 0x00000800);
            permission(context, text, R.string.details_permission_keyboard, computer.permission, 0x00001000);
            permission(context, text, R.string.details_permission_commands, computer.permission, 0x00100000);
            permission(context, text, R.string.details_permission_list, computer.permission, 0x01000000);
            // Starting a game includes watching it
            permission(context, text, R.string.details_permission_view, computer.permission, 0x06000000);
            permission(context, text, R.string.details_permission_launch, computer.permission, 0x04000000);
        }
        return text.toString().trim();
    }

    public static String of(Context context, NvApp app) {
        StringBuilder text = new StringBuilder();
        add(context, text, R.string.details_name, app.getAppName());
        if (app.isHdrSupported()) {
            add(context, text, R.string.details_hdr, context.getString(R.string.details_yes));
        }
        add(context, text, R.string.details_id, app.getAppId());
        add(context, text, R.string.details_uuid, app.getAppUUID());
        return text.toString().trim();
    }

    private static int stateOf(ComputerDetails computer) {
        switch (computer.state) {
            case ONLINE:
                return R.string.details_state_on;
            case OFFLINE:
                return R.string.details_state_off;
            default:
                return R.string.details_state_unknown;
        }
    }

    private static String yesOrNo(Context context, boolean yes) {
        return context.getString(yes ? R.string.details_yes : R.string.details_no);
    }

    private static void add(Context context, StringBuilder text, int line, Object value) {
        if (value != null && !value.toString().isEmpty()) {
            text.append(context.getString(line, value.toString())).append('\n');
        }
    }

    private static void permission(Context context, StringBuilder text, int name, int permissions, int needed) {
        text.append(context.getString(R.string.details_permission_line, context.getString(name),
                yesOrNo(context, (permissions & needed) != 0))).append('\n');
    }
}
