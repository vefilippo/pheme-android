package com.limelight;

import android.content.Context;

import com.limelight.nvstream.StreamProblem;

/** The steps to a stream in words for the user. The library that connects names them in technical English. */
final class StreamStages {
    private StreamStages() {}

    /** What is being done now. */
    static String describe(Context context, String stage) {
        boolean technical = stage.endsWith(" initialization") || stage.endsWith(" establishment");
        if (stage.equals("name resolution")) {
            return context.getString(R.string.screens_stage_find);
        }
        if (stage.equals("RTSP handshake") || stage.equals("platform initialization")) {
            return context.getString(R.string.screens_stage_agree);
        }
        if (technical && stage.startsWith("video")) {
            return context.getString(R.string.screens_stage_picture);
        }
        if (technical && (stage.startsWith("audio") || stage.startsWith("microphone"))) {
            return context.getString(R.string.screens_stage_sound);
        }
        if (technical) {
            return context.getString(R.string.screens_stage_controls);
        }
        // The PC is starting the game
        return context.getString(R.string.screens_stage_start, stage);
    }

    /** Why no stream starts, or not as it was asked for. */
    static String explain(Context context, StreamProblem problem) {
        return context.getString(text(problem));
    }

    private static int text(StreamProblem problem) {
        switch (problem) {
            case UNKNOWN_VERSION: return R.string.screens_error_not_understood;
            case NOT_PAIRED: return R.string.screens_error_not_paired;
            case PC_NOT_OVER_4K: return R.string.screens_start_pc_4k;
            case DEVICE_NOT_OVER_4K: return R.string.screens_start_device_4k;
            case GAME_NOT_FOUND: return R.string.screens_start_no_game;
            case RESUME_FAILED: return R.string.screens_start_not_resumed;
            case OTHER_DEVICE: return R.string.screens_error_other_device;
            case MINIMIZED: return R.string.screens_start_minimized;
            case ANOTHER_GAME: return R.string.screens_start_another_game;
            case QUIT_FAILED: return R.string.screens_start_not_quit;
            case LAUNCH_FAILED: return R.string.screens_start_not_launched;
            case NO_HDR: return R.string.screens_start_no_hdr;
            case NO_4K: return R.string.screens_start_no_4k;
        }
        return R.string.screens_error_unknown;
    }

    /** A step's text as part of a sentence. */
    static String asPart(String text) {
        return text.endsWith("…") ? text.substring(0, text.length() - 1) : text;
    }
}
