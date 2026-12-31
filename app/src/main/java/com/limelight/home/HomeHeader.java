package com.limelight.home;

import android.content.Context;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.limelight.R;

/** How the top of the page fits its width. */
final class HomeHeader {
    private HomeHeader() {}

    /**
     * Logo and buttons on one line, or the buttons below the logo, as wide as the page. There the profile has a line of
     * its own if the text is so large that even "Default" would be cut beside the other two.
     *
     * @param width of the page, and inside its padding
     */
    static void arrange(View header, int width, int inside) {
        Context context = header.getContext();
        boolean wide = width >= header.getResources().getDimensionPixelSize(R.dimen.op_home_wide);
        LinearLayout top = header.findViewById(R.id.op_home_top);
        LinearLayout buttons = header.findViewById(R.id.op_home_buttons);
        LinearLayout others = header.findViewById(R.id.op_home_other_buttons);
        TextView profile = header.findViewById(R.id.profilesButton);
        TextView help = header.findViewById(R.id.helpButton), settings = header.findViewById(R.id.settingsButton);

        top.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        top.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.LEFT);

        LinearLayout.LayoutParams line = (LinearLayout.LayoutParams) buttons.getLayoutParams();
        line.width = wide ? 0 : ViewGroup.LayoutParams.MATCH_PARENT;
        line.weight = wide ? 1 : 0;
        line.topMargin = wide ? 0 : header.getResources().getDimensionPixelSize(R.dimen.op_radius_control);
        buttons.setLayoutParams(line);

        int padding = header.getResources().getDimensionPixelSize(wide ? R.dimen.op_pill_padding : R.dimen.op_home_narrow_button_padding);
        for (TextView button : new TextView[]{profile, help, settings}) {
            button.setPadding(padding, button.getPaddingTop(), padding, button.getPaddingBottom());
        }

        int gap = header.getResources().getDimensionPixelSize(R.dimen.op_home_button_side_gap);
        LinearLayout.LayoutParams helpPlace = (LinearLayout.LayoutParams) help.getLayoutParams(), settingsPlace = (LinearLayout.LayoutParams) settings.getLayoutParams();
        helpPlace.leftMargin = settingsPlace.leftMargin = gap;
        boolean stacked = false;
        if (!wide) {
            int room = inside - top.getPaddingLeft() - top.getPaddingRight() - widthOf(help) - widthOf(settings) - 2 * padding;
            stacked = !fitsOnTwoLines(context.getString(R.string.home_profile, context.getString(R.string.home_profile_default)), profile.getPaint(), room);
        }
        buttons.setOrientation(stacked ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);

        // Side by side they hardly fit in Italian: then the profile takes a second line, and all are as high as that
        int height = wide || stacked ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT;
        helpPlace.height = settingsPlace.height = height;
        if (stacked) {
            (help.getVisibility() == View.GONE ? settingsPlace : helpPlace).leftMargin = 0;
        }
        profile.setMaxLines(wide ? 1 : 2);

        // A long profile name gives way to the other buttons
        LinearLayout.LayoutParams name = (LinearLayout.LayoutParams) profile.getLayoutParams();
        name.width = stacked ? ViewGroup.LayoutParams.MATCH_PARENT : wide ? ViewGroup.LayoutParams.WRAP_CONTENT : 0;
        name.weight = wide || stacked ? 0 : 1;
        name.height = height;
        name.leftMargin = 0;
        profile.setMaxWidth(wide ? header.getResources().getDimensionPixelSize(R.dimen.op_home_profile_max) : Integer.MAX_VALUE);
        profile.setLayoutParams(name);

        LinearLayout.LayoutParams rest = (LinearLayout.LayoutParams) others.getLayoutParams();
        rest.width = stacked ? ViewGroup.LayoutParams.MATCH_PARENT : ViewGroup.LayoutParams.WRAP_CONTENT;
        rest.height = height;
        rest.topMargin = stacked ? header.getResources().getDimensionPixelSize(R.dimen.op_home_button_gap) : 0;
        others.setLayoutParams(rest);

        arrangeConsoles(header, inside, gap);
    }

    /** "Add a console" beside the title, or below it if they don't fit. */
    private static void arrangeConsoles(View header, int inside, int gap) {
        LinearLayout line = header.findViewById(R.id.op_home_consoles_line);
        TextView title = header.findViewById(R.id.op_home_consoles_title), add = header.findViewById(R.id.manuallyAddPc);
        LinearLayout.LayoutParams titlePlace = (LinearLayout.LayoutParams) title.getLayoutParams(), addPlace = (LinearLayout.LayoutParams) add.getLayoutParams();
        addPlace.leftMargin = gap;
        boolean below = !fitsOnTwoLines(title.getText().toString(), title.getPaint(),
                inside - line.getPaddingLeft() - line.getPaddingRight() - widthOf(add));
        line.setOrientation(below ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        line.setGravity(below ? Gravity.LEFT : Gravity.CENTER_VERTICAL);
        titlePlace.width = below ? ViewGroup.LayoutParams.MATCH_PARENT : 0;
        titlePlace.weight = below ? 0 : 1;
        title.setLayoutParams(titlePlace);
        addPlace.leftMargin = below ? 0 : gap;
        addPlace.topMargin = below ? header.getResources().getDimensionPixelSize(R.dimen.op_radius_control) : 0;
        add.setLayoutParams(addPlace);
    }

    /** With its margin, or 0 if it isn't there. */
    private static int widthOf(TextView button) {
        if (button.getVisibility() == View.GONE) {
            return 0;
        }
        button.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
        return button.getMeasuredWidth() + ((LinearLayout.LayoutParams) button.getLayoutParams()).leftMargin;
    }

    private static boolean fitsOnTwoLines(String text, TextPaint paint, int width) {
        for (String word : text.split(" ")) {
            if (Layout.getDesiredWidth(word, paint) > width) {
                return false;
            }
        }
        return new StaticLayout(text, paint, width, Layout.Alignment.ALIGN_NORMAL, 1, 0, true).getLineCount() <= 2;
    }
}
