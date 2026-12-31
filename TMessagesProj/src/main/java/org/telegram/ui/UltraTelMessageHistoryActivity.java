package org.telegram.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.view.View;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.UltraTelMessageHistory;
import org.telegram.messenger.UserConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;

/** Account-local archive, independent of ordinary conversations. */
public final class UltraTelMessageHistoryActivity extends UniversalFragment {
    private static final int DELETED=10, EDITED=11, CLEAR=12, MEDIA=13, ENTRY_BASE=100;
    private ArrayList<UltraTelMessageHistory.Entry> entries=new ArrayList<>();
    private boolean loaded, destroyed;
    private final long owner;

    public UltraTelMessageHistoryActivity(int account) {
        setCurrentAccount(account);
        owner=UserConfig.getInstance(account).getClientUserId();
    }

    @Override protected boolean useSimpleActionBar() { return true; }
    @Override protected RecyclerListView getListViewForSimpleGlass() { return listView; }
    @Override public boolean isSupportEdgeToEdge() { return true; }
    @Override protected CharSequence getTitle() { return getString(R.string.UltraTelHistoryTitle); }

    @Override public View createView(Context context) {
        setHasOwnBackground(true);
        View view=super.createView(context);
        if (simpleActionBar != null) simpleActionBar.setBackButtonImage(parentLayout != null && parentLayout.isRightLayout()
            ? R.drawable.ic_ab_close : R.drawable.ic_ab_back);
        listView.setSections();
        listView.setSectionsDrawBackground(true);
        refresh();
        return view;
    }
    private void refresh() {
        UltraTelMessageHistory.load(currentAccount, rows -> {
            if (destroyed || owner!=UserConfig.getInstance(currentAccount).getClientUserId() || listView==null) return;
            entries=rows; loaded=true;
            listView.adapter.update(true);
        });
    }
    @Override public void onResume() { super.onResume(); UltraTelMessageHistory.clearPreview(currentAccount); if (listView!=null) refresh(); }
    @Override public void onFragmentDestroy() { destroyed=true; UltraTelMessageHistory.clearPreview(currentAccount); super.onFragmentDestroy(); }
    private String kind(int k) { return getString(k==UltraTelMessageHistory.DELETED ? R.string.UltraTelHistoryDeleted : R.string.UltraTelHistoryEdited); }
    @Override protected void fillItems(ArrayList<UItem> items,UniversalAdapter adapter) {
        items.add(UItem.asCheck(DELETED,kind(UltraTelMessageHistory.DELETED)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.DELETED)));
        items.add(UItem.asCheck(EDITED,kind(UltraTelMessageHistory.EDITED)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.EDITED)));
        items.add(UItem.asCheck(MEDIA,getString(R.string.UltraTelHistoryMedia)).setChecked(UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.MEDIA)));
        items.add(UItem.asShadow(getString(R.string.UltraTelHistoryInfo)));
        items.add(UItem.asButton(CLEAR,getString(R.string.ClearHistory)));
        items.add(UItem.asShadow(null));
        items.add(UItem.asHeader(getString(R.string.UltraTelHistoryTitle)));
        if (owner!=UserConfig.getInstance(currentAccount).getClientUserId()) return;
        if (entries.isEmpty()) {
            if (loaded) items.add(UItem.asShadow(getString(R.string.NoMessages)));
        } else {
            for(int i=0;i<entries.size();i++){
                UltraTelMessageHistory.Entry e=entries.get(i);
                items.add(UItem.asButton(ENTRY_BASE+i,e.chat,(e.hasMedia()?"📎 ":"")+kind(e.kind)));
            }
            items.add(UItem.asShadow(null));
        }
    }
    @Override protected void onClick(UItem item,View view,int position,float x,float y) {
        if (owner!=UserConfig.getInstance(currentAccount).getClientUserId()) return;
        if (item.id==DELETED || item.id==EDITED || item.id==MEDIA) {
            int k=item.id==DELETED?UltraTelMessageHistory.DELETED:item.id==EDITED?UltraTelMessageHistory.EDITED:UltraTelMessageHistory.MEDIA;
            UltraTelMessageHistory.setEnabled(currentAccount,k,!UltraTelMessageHistory.enabled(currentAccount,k));
            entries.removeIf(e -> e.kind==k && !UltraTelMessageHistory.enabled(currentAccount,k));
            if(k==UltraTelMessageHistory.MEDIA && !UltraTelMessageHistory.enabled(currentAccount,k)){
                for(UltraTelMessageHistory.Entry e:entries){e.assetId="";e.mediaBytes=0;e.mediaName="";e.mime="";}
                entries.removeIf(e -> e.text.isEmpty());
            }
            listView.adapter.update(true); refresh(); return;
        }
        if (getParentActivity()==null)return;
        if (item.id==CLEAR) {
            showDialog(new AlertDialog.Builder(getParentActivity()).setTitle(getString(R.string.ClearHistory))
                .setMessage(getString(R.string.UltraTelHistoryTitle))
                .setPositiveButton(getString(R.string.ClearHistory),(d,w)->UltraTelMessageHistory.clear(currentAccount,this::refresh))
                .setNegativeButton(getString(R.string.Cancel),null).create());
            return;
        }
        int pos=item.id-ENTRY_BASE;
        if (pos>=0 && pos<entries.size()) {
            UltraTelMessageHistory.Entry e=entries.get(pos);
            // Plain text; an already archived attachment opens only on explicit user action.
            String body=kind(e.kind)+"\n"+LocaleController.formatDateTime((int)(e.time/1000),true)+"\n\n"+e.text;
            if(!e.mediaName.isEmpty())body+="\n\n📎 "+e.mediaName;
            if(e.hasMedia())body+=" ("+AndroidUtilities.formatFileSize(e.mediaBytes)+")";
            AlertDialog.Builder details=new AlertDialog.Builder(getParentActivity()).setTitle(e.chat).setMessage(body);
            if(e.hasMedia()){
                details.setPositiveButton(getString(R.string.Open),(d,w)->UltraTelMessageHistory.openMedia(currentAccount,e,file->{
                    if(destroyed || owner!=UserConfig.getInstance(currentAccount).getClientUserId() ||
                       !UltraTelMessageHistory.enabled(currentAccount,e.kind) || !UltraTelMessageHistory.enabled(currentAccount,UltraTelMessageHistory.MEDIA) ||
                       getParentActivity()==null){
                        if(file!=null)file.delete();
                        return;
                    }
                    try {
                        if(file!=null && AndroidUtilities.openForView(file,file.getName(),e.mime,getParentActivity(),null,true))return;
                    }catch(Exception ignored){}
                    if(file!=null)file.delete();
                    showDialog(new AlertDialog.Builder(getParentActivity()).setMessage(getString(R.string.ErrorOccurred))
                       .setPositiveButton(getString(R.string.OK),null).create());
                })).setNegativeButton(getString(R.string.Cancel),null);
            }else details.setPositiveButton(getString(R.string.OK),null);
            showDialog(details.create());
        }
    }
    @Override protected boolean onLongClick(UItem item,View view,int position,float x,float y) { return false; }
}
