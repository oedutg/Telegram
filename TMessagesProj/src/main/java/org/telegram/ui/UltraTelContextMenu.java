package org.telegram.ui;

import android.content.Context;
import android.os.Build;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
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
        CharSequence visibleLabel = label;
        int customIcon = 0;
        // These three source labels are the existing UltraTel action identifiers.
        // The ordinary Telegram actions keep their own labels and icons.
        if ("Editar e Enviar".contentEquals(label)) {
            visibleLabel = LocaleController.getString(R.string.UltraTelQuickEditSend);
            customIcon = R.drawable.ultratel_action_edit_send;
        } else if ("Encaminhamento Direto".contentEquals(label)) {
            visibleLabel = LocaleController.getString(R.string.UltraTelQuickDirectForward);
            customIcon = R.drawable.ultratel_action_direct;
        } else if ("Envio múltiplo".contentEquals(label)) {
            visibleLabel = LocaleController.getString(R.string.UltraTelQuickBulkSend);
            customIcon = R.drawable.ultratel_action_bulk;
        }
        if (customIcon != 0) {
            cell.imageView.setImageResource(customIcon);
        }
        cell.setItemHeight(72);
        cell.textView.setVisibility(View.VISIBLE);
        cell.textView.setText(visibleLabel);
        cell.textView.setSingleLine(false);
        cell.textView.setMaxLines(2);
        cell.textView.setEllipsize(TextUtils.TruncateAt.END);
        cell.textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        cell.textView.setGravity(Gravity.CENTER);
        cell.textView.setPadding(AndroidUtilities.dp(3), 0, AndroidUtilities.dp(3), 0);
        FrameLayout.LayoutParams text = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(34), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        text.bottomMargin = AndroidUtilities.dp(3);
        cell.textView.setLayoutParams(text);
        FrameLayout.LayoutParams icon = (FrameLayout.LayoutParams) cell.imageView.getLayoutParams();
        icon.width = AndroidUtilities.dp(26);
        icon.height = AndroidUtilities.dp(26);
        icon.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        icon.topMargin = AndroidUtilities.dp(7);
        cell.imageView.setLayoutParams(icon);
        cell.setContentDescription(visibleLabel);
        cell.setFocusable(true);
        if (Build.VERSION.SDK_INT >= 26) {
            cell.setTooltipText(visibleLabel);
        }
        row.addView(cell, new LinearLayout.LayoutParams(0, AndroidUtilities.dp(72), 1f));
    }
}
