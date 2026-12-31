package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.ContactsController;
import org.telegram.messenger.R;
import org.telegram.messenger.UltraTelQuietSettings;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Native privacy shortcuts and opt-in silent delivery; no changes to Telegram visibility signals. */
public class UltraTelGhostSettingsActivity extends UniversalFragment {
    private static final int LAST_SEEN = 1, PHONE = 2, PHOTO = 3, FORWARDS = 4, QUIET = 5;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        View view = super.createView(context);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return view;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.UltraTelGhostMode);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        items.add(UItem.asHeader(getString(R.string.PrivacySettings)));
        items.add(UItem.asButton(LAST_SEEN, getString(R.string.PrivacyLastSeen)));
        items.add(UItem.asButton(PHONE, getString(R.string.PrivacyPhone)));
        items.add(UItem.asButton(PHOTO, getString(R.string.PrivacyProfilePhoto)));
        items.add(UItem.asButton(FORWARDS, getString(R.string.PrivacyForwards)));
        items.add(UItem.asShadow(getString(R.string.UltraTelGhostPrivacyInfo)));
        items.add(UItem.asCheck(QUIET, getString(R.string.UltraTelQuietSend)).setChecked(UltraTelQuietSettings.isEnabled(currentAccount)));
        items.add(UItem.asShadow(getString(R.string.UltraTelQuietSendInfo)));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        switch (item.id) {
            case LAST_SEEN:
                presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_LASTSEEN, true));
                break;
            case PHONE:
                presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_PHONE, true));
                break;
            case PHOTO:
                presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_PHOTO, true));
                break;
            case FORWARDS:
                presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_FORWARDS, true));
                break;
            case QUIET:
                UltraTelQuietSettings.setEnabled(currentAccount, !UltraTelQuietSettings.isEnabled(currentAccount));
                listView.adapter.update(true);
                break;
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
