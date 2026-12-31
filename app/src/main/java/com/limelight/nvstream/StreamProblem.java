package com.limelight.nvstream;

/** What stands in the way of a stream before it starts. The listener finds the words for the user. */
public enum StreamProblem {
    UNKNOWN_VERSION,
    NOT_PAIRED,
    PC_NOT_OVER_4K,
    DEVICE_NOT_OVER_4K,
    GAME_NOT_FOUND,
    RESUME_FAILED,
    OTHER_DEVICE,
    MINIMIZED,
    /** One that the user hasn't agreed to quit. */
    ANOTHER_GAME,
    QUIT_FAILED,
    LAUNCH_FAILED,
    /** The stream starts all the same, without HDR. */
    NO_HDR,
    /** The stream starts all the same, in 1080p. */
    NO_4K
}
