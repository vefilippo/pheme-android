package com.limelight.phonekeyboard;

import android.app.Activity;

import com.limelight.R;
import com.limelight.ui.kit.ActionItem;
import com.limelight.ui.kit.ActionSheet;
import com.limelight.ui.kit.Question;
import com.limelight.utils.UiHelper;

import java.util.ArrayList;
import java.util.List;

/** Lists the paired phones; picking one offers to remove it. */
public final class PairedPhonesDialog {
    private static final int PAIR_NEW = -1;

    private PairedPhonesDialog() {}

    public static void show(Activity activity) {
        PhoneKeyboardService service = PhoneKeyboardService.get(activity);
        List<PairedPhone> phones = service.store().list();

        List<ActionItem> items = new ArrayList<>();
        for (int i = 0; i < phones.size(); i++) {
            PairedPhone phone = phones.get(i);
            items.add(new ActionItem(i, phone.label + " · " + (phone.lastUsedMs == 0 ? activity.getString(R.string.screens_phones_unused)
                    : activity.getString(R.string.phone_keyboard_last_used, UiHelper.dateAndTime(activity, phone.lastUsedMs))), false, null));
        }
        items.add(new ActionItem(PAIR_NEW, activity.getString(R.string.phone_keyboard_pair_new), false, null));

        ActionSheet.show(activity, activity.getString(R.string.title_phone_keyboard_paired_phones),
                activity.getString(phones.isEmpty() ? R.string.phone_keyboard_none : R.string.screens_phones_pick), items, id -> {
                    if (id == PAIR_NEW) {
                        PairPhoneDialog.show(activity);
                    } else {
                        askRemove(activity, service, phones.get(id));
                    }
                }, null);
    }

    private static void askRemove(Activity activity, PhoneKeyboardService service, PairedPhone phone) {
        Question.show(activity, activity.getString(R.string.screens_phones_remove_title, phone.label),
                activity.getString(R.string.screens_phones_remove_message), activity.getString(R.string.screens_phones_remove), true, () -> {
                    service.store().remove(phone.id);
                    service.refresh();
                    show(activity);
                }, () -> show(activity));
    }
}
