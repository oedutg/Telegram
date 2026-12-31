package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.ContactsController;
import org.telegram.messenger.R;
import org.telegram.messenger.UltraTelGhostConfig;
import org.telegram.messenger.UltraTelQuietSettings;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

public class UltraTelGhostSettingsActivity extends UniversalFragment {
    private static final int MASTER = 100, READ = 101, STORY = 102, ONLINE = 103,
            TYPING = 104, OFFLINE = 105, INTERACT = 106, QUIET = 107, LAST_SEEN = 108, HISTORY = 109;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        View view = super.createView(context);
        if (simpleActionBar != null) {
            simpleActionBar.setBackButtonImage(parentLayout != null && parentLayout.isRightLayout()
                    ? R.drawable.ic_ab_close : R.drawable.ic_ab_back);
        }
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        return view;
    }

    // Let BaseFragment attach the native glass header and reserve the status bar,
    // action bar and navigation bar insets, just like PrivacySettingsActivity.
    @Override
    protected RecyclerListView getListViewForSimpleGlass() {
        return listView;
    }

    @Override
    public boolean isSupportEdgeToEdge() {
        return true;
    }

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.UltraTelGhostMode);
    }

    private UItem feature(int id, int text, int flag) {
        return UItem.asCheck(id, getString(text)).setChecked(UltraTelGhostConfig.enabled(currentAccount, flag));
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        int mask = UltraTelGhostConfig.mask(currentAccount);
        items.add(UItem.asCheck(MASTER, getString(R.string.UltraTelGhostMode) + " " + Integer.bitCount(mask) + "/5")
                .setChecked(mask == UltraTelGhostConfig.ALL));
        items.add(feature(READ, R.string.UltraTelGhostHideRead, UltraTelGhostConfig.HIDE_READ));
        items.add(feature(STORY, R.string.UltraTelGhostHideStory, UltraTelGhostConfig.HIDE_STORY));
        items.add(feature(ONLINE, R.string.UltraTelGhostHideOnline, UltraTelGhostConfig.HIDE_ONLINE));
        items.add(feature(TYPING, R.string.UltraTelGhostHideTyping, UltraTelGhostConfig.HIDE_TYPING));
        items.add(feature(OFFLINE, R.string.UltraTelGhostAutoOffline, UltraTelGhostConfig.AUTO_OFFLINE));
        items.add(UItem.asShadow(getString(R.string.UltraTelGhostPrivacyInfo)));
        items.add(UItem.asCheck(INTERACT, getString(R.string.UltraTelGhostReadInteract))
                .setChecked(UltraTelGhostConfig.readOnInteraction(currentAccount)));
        items.add(UItem.asShadow(getString(R.string.UltraTelGhostReadInteractInfo)));
        items.add(UItem.asCheck(QUIET, getString(R.string.UltraTelQuietSend)).setChecked(UltraTelQuietSettings.isEnabled(currentAccount)));
        items.add(UItem.asShadow(getString(R.string.UltraTelQuietSendInfo)));
        items.add(UItem.asButton(LAST_SEEN, getString(R.string.PrivacyLastSeen)));
        items.add(UItem.asButton(HISTORY, getString(R.string.UltraTelHistoryTitle)));
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        int mask = UltraTelGhostConfig.mask(currentAccount);
        int feature = 0;
        switch (item.id) {
            case MASTER: UltraTelGhostConfig.setMask(currentAccount, mask == UltraTelGhostConfig.ALL ? 0 : UltraTelGhostConfig.ALL); break;
            case READ: feature = UltraTelGhostConfig.HIDE_READ; break;
            case STORY: feature = UltraTelGhostConfig.HIDE_STORY; break;
            case ONLINE: feature = UltraTelGhostConfig.HIDE_ONLINE; break;
            case TYPING: feature = UltraTelGhostConfig.HIDE_TYPING; break;
            case OFFLINE: feature = UltraTelGhostConfig.AUTO_OFFLINE; break;
            case INTERACT: UltraTelGhostConfig.setReadOnInteraction(currentAccount, !UltraTelGhostConfig.readOnInteraction(currentAccount)); break;
            case QUIET: UltraTelQuietSettings.setEnabled(currentAccount, !UltraTelQuietSettings.isEnabled(currentAccount)); break;
            case LAST_SEEN:
                presentFragment(new PrivacyControlActivity(ContactsController.PRIVACY_RULES_TYPE_LASTSEEN, true));
                return;
            case HISTORY:
                presentFragment(new UltraTelMessageHistoryActivity(currentAccount));
                return;
            default: return;
        }
        if (feature != 0) UltraTelGhostConfig.setMask(currentAccount, mask ^ feature);
        listView.adapter.update(true);
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}

