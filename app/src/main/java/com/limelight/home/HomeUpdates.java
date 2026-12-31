package com.limelight.home;

import androidx.annotation.Nullable;

import com.limelight.computers.ComputerManagerService.ComputerManagerBinder;

/** The activity's side of the home screen: the service that watches the PCs. Main thread only. */
public interface HomeUpdates {
    /** Null until the service is ready. */
    @Nullable
    ComputerManagerBinder binder();

    /** Does nothing while the activity isn't in the foreground. */
    void startUpdates();

    void stopUpdates();
}
