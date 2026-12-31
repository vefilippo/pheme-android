package com.limelight;

import android.app.Application;

import com.limelight.phonekeyboard.PhoneKeyboardService;
import com.limelight.profiles.ProfilesManager;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.UiHelper;

public class ArtemisApplication extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        ProfilesManager profilesManager = ProfilesManager.getInstance();
        if (!profilesManager.load(this)) {
            ShortMessage.show(UiHelper.inAppLanguage(this), R.string.profile_manager_failed_to_load, true);
        }
        // Starts the phone keyboard server if phones are already paired (no-op otherwise).
        PhoneKeyboardService.get(this).refresh();
    }
}