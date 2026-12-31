package com.limelight;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.profiles.ProfilesAdapter;
import com.limelight.profiles.ProfilesManager;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.utils.UiHelper;

/** The profiles. OK on one opens what can be done with it. */
public class ProfilesActivity extends AppCompatActivity implements ProfilesManager.ProfileChangeListener {
    private ProfilesAdapter adapter;
    private RecyclerView recyclerView;
    private View emptyState, newProfile;

    /** The language belongs to the activity itself, so that no change of the device takes it away. */
    @Override
    protected void attachBaseContext(Context newBase) {
        applyOverrideConfiguration(UiHelper.languageOverride(newBase));
        super.attachBaseContext(newBase);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.op_profiles);
        UiHelper.notifyOpossumPage(this);

        recyclerView = findViewById(R.id.profilesRecyclerView);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        // Rows change at once
        recyclerView.setItemAnimator(null);
        adapter = new ProfilesAdapter(this);
        recyclerView.setAdapter(adapter);
        emptyState = findViewById(R.id.emptyState);

        newProfile = findViewById(R.id.op_profiles_new);
        FocusOutline.apply(newProfile, R.drawable.op_focus_pill);
        newProfile.setOnClickListener(v -> startActivity(new Intent(this, EditProfileActivity.class)));

        ProfilesManager.getInstance().addListener(this);
        updateUI();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // The times
        updateUI();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ProfilesManager.getInstance().removeListener(this);
    }

    @Override
    public void onProfilesChanged() {
        runOnUiThread(this::updateUI);
    }

    private void updateUI() {
        boolean empty = ProfilesManager.getInstance().getProfiles().isEmpty();
        boolean hadFocus = recyclerView.hasFocus();
        recyclerView.setVisibility(empty ? View.GONE : View.VISIBLE);
        findViewById(R.id.op_profiles_frame).setVisibility(empty ? View.GONE : View.VISIBLE);
        emptyState.setVisibility(empty ? View.VISIBLE : View.GONE);
        adapter.notifyDataSetChanged();
        if (empty && hadFocus) {
            newProfile.requestFocus();
        }
    }
}
