package com.limelight.ui.kit;

import androidx.annotation.Nullable;

/** One row of an {@link ActionSheet}. */
public final class ActionItem {
    /** What the sheet reports when this row is picked. */
    public final int id;
    public final CharSequence label;
    /** Destroys something: shown in the danger colour. */
    public final boolean danger;
    /** On or off, or null for a row that is neither. */
    @Nullable
    public final Boolean checked;

    public ActionItem(int id, CharSequence label, boolean danger, @Nullable Boolean checked) {
        this.id = id;
        this.label = label;
        this.danger = danger;
        this.checked = checked;
    }
}
