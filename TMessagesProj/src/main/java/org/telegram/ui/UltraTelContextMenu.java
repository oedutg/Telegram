package org.telegram.ui;

import android.content.Context;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.ui.ActionBar.ActionBarMenuSubItem;
import org.telegram.ui.ActionBar.Theme;

/** Presentation only: ChatActivity continues to decide which actions are permitted. */
public final class UltraTelContextMenu {
    private UltraTelContextMenu() {}

    public static void styleItem(ActionBarMenuSubItem cell) {
        final boolean rtl = LocaleController.isRTL;
        FrameLayout.LayoutParams icon = (FrameLayout.LayoutParams) cell.imageView.getLayoutParams();
        icon.gravity = Gravity.CENTER_VERTICAL | (rtl ? Gravity.LEFT : Gravity.RIGHT);
        cell.imageView.setLayoutParams(icon);
        int inset = cell.imageView.getVisibility() == View.VISIBLE ? AndroidUtilities.dp(38) : 0;
        cell.textView.setPadding(rtl ? inset : 0, 0, rtl ? 0 : inset, 0);
        cell.setPadding(AndroidUtilities.dp(16), 0, AndroidUtilities.dp(16), 0);
        cell.setItemHeight(48);
    }

    public static LinearLayout createActionRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumWidth(AndroidUtilities.dp(220));
        return row;
    }

    public static void addAction(LinearLayout row, ActionBarMenuSubItem cell, CharSequence label,
                                 Theme.ResourcesProvider provider) {
        if (row.getChildCount() > 0) {
            View separator = new View(row.getContext());
            separator.setBackgroundColor(Theme.multAlpha(Theme.getColor(Theme.key_actionBarDefaultSubmenuItem, provider), 0.18f));
            separator.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(separator, new LinearLayout.LayoutParams(AndroidUtilities.dp(1), AndroidUtilities.dp(24)));
        }
        cell.setMinimumWidth(0);
        cell.setPadding(0, 0, 0, 0);
        cell.textView.setVisibility(View.GONE);
        FrameLayout.LayoutParams icon = (FrameLayout.LayoutParams) cell.imageView.getLayoutParams();
        icon.gravity = Gravity.CENTER;
        cell.imageView.setLayoutParams(icon);
        cell.setContentDescription(label);
        cell.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) {
            cell.setTooltipText(label);
        }
        row.addView(cell, new LinearLayout.LayoutParams(0, AndroidUtilities.dp(48), 1f));
    }
}
