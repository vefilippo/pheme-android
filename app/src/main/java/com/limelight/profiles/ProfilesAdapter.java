package com.limelight.profiles;

import android.app.Activity;
import android.content.Intent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.limelight.EditProfileActivity;
import com.limelight.R;
import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.FocusOutline;
import com.limelight.ui.kit.Question;
import com.limelight.ui.kit.ShortMessage;
import com.limelight.utils.UiHelper;

import java.util.Arrays;

public class ProfilesAdapter extends RecyclerView.Adapter<ProfilesAdapter.ProfileViewHolder> {
    static final int USE = 1, EDIT = 2, DELETE = 3;

    private final Activity activity;
    private final ProfilesManager profilesManager;

    public ProfilesAdapter(Activity activity) {
        this.activity = activity;
        this.profilesManager = ProfilesManager.getInstance();
        // So the focus stays on its profile when the list is filled again
        setHasStableIds(true);
    }

    @Override
    public long getItemId(int position) {
        return profilesManager.getProfiles().get(position).getUuid().getMostSignificantBits();
    }

    @NonNull
    @Override
    public ProfileViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(activity).inflate(R.layout.op_profile, parent, false);
        FocusOutline.apply(view, R.drawable.op_focus_card);
        return new ProfileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ProfileViewHolder holder, int position) {
        SettingsProfile profile = profilesManager.getProfiles().get(position);
        boolean active = isActive(profile);
        String changed = UiHelper.dateAndTime(activity, profile.getModifiedUtc());

        holder.name.setText(profile.getName());
        holder.state.setText(activity.getString(active ? R.string.screens_profiles_in_use : R.string.screens_profiles_changed, changed));
        holder.dot.setVisibility(active ? View.VISIBLE : View.GONE);
        holder.itemView.setSelected(active);
        holder.itemView.setOnClickListener(v -> showActions(profile));
    }

    private boolean isActive(SettingsProfile profile) {
        SettingsProfile active = profilesManager.getActive();
        return active != null && active.getUuid().equals(profile.getUuid());
    }

    private void showActions(SettingsProfile profile) {
        ActionSheet.show(activity, profile.getName(), null, Arrays.asList(
                new ActionItem(USE, activity.getString(isActive(profile) ? R.string.screens_profiles_stop : R.string.screens_profiles_use), false, null),
                new ActionItem(EDIT, activity.getString(R.string.screens_profiles_edit), false, null),
                new ActionItem(DELETE, activity.getString(R.string.screens_profiles_delete), true, null)), id -> {
            switch (id) {
                case USE: use(profile); break;
                case EDIT:
                    activity.startActivity(new Intent(activity, EditProfileActivity.class)
                            .putExtra("profileUuid", profile.getUuid().toString()));
                    break;
                case DELETE: askDelete(profile); break;
            }
        }, null);
    }

    private void use(SettingsProfile profile) {
        boolean stop = isActive(profile);
        profilesManager.setActive(stop ? null : profile.getUuid());
        profilesManager.save(activity);
        ShortMessage.show(activity, stop ? activity.getString(R.string.screens_profiles_now_none)
                : activity.getString(R.string.screens_profiles_now, profile.getName()), false);
    }

    private void askDelete(SettingsProfile profile) {
        Question.show(activity, activity.getString(R.string.screens_profiles_delete_title, profile.getName()),
                activity.getString(R.string.screens_profiles_delete_message), activity.getString(R.string.screens_profiles_delete), true, () -> {
                    profilesManager.delete(profile.getUuid());
                    profilesManager.save(activity);
                    ShortMessage.show(activity, activity.getString(R.string.screens_profiles_deleted, profile.getName()), false);
                }, null);
    }

    @Override
    public int getItemCount() {
        return profilesManager.getProfiles().size();
    }

    static class ProfileViewHolder extends RecyclerView.ViewHolder {
        final TextView name, state;
        final View dot;

        ProfileViewHolder(@NonNull View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.profileName);
            state = itemView.findViewById(R.id.profileTimestamp);
            dot = itemView.findViewById(R.id.op_profile_dot);
        }
    }
}
