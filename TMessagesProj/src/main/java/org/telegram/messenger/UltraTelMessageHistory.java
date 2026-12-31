package org.telegram.messenger;

import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;

import androidx.core.util.Consumer;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.SQLite.SQLiteCursor;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tlgen.TLGen_Chat;
import org.telegram.tlgen.TLGen_User;
import org.telegram.tlgen.TLGen_Dialog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Optional, on-device text history. Never modifies normal Telegram message deletion or sends anything. */
public final class UltraTelMessageHistory {
    public static final int DELETED = 1, EDITED = 2;
    private static final int ALL = DELETED | EDITED, LIMIT = 500, MAX_FILE = 16 * 1024 * 1024;
    private static final long RETENTION = 30L * 24 * 60 * 60 * 1000;
    private static final String PREFIX = "ultratel_local_history_";
    private static final Object LOCK = new Object();

    public static final class Entry {
        public final long dialogId, time;
        public final int messageId, kind, version;
        public final String chat, text;
        Entry(long dialogId, int messageId, int kind, int version, long time, String chat, String text) {
            this.dialogId = dialogId; this.messageId = messageId; this.kind = kind; this.version=version;
            this.time = time; this.chat = chat; this.text = text;
        }
        Entry(JSONObject o) throws Exception {
            this(o.getLong("dialog"), o.getInt("message"), o.getInt("kind"),
                o.optInt("version"), o.getLong("time"), o.getString("chat"), o.getString("text"));
        }
        JSONObject json() throws Exception {
            return new JSONObject().put("dialog",dialogId).put("message",messageId)
                .put("kind",kind).put("version",version).put("time",time).put("chat",chat).put("text",text);
        }
    }
    private UltraTelMessageHistory() {}
    private static long owner(int account) { return UserConfig.getInstance(account).getClientUserId(); }
    private static SharedPreferences prefs(int account) { return MessagesController.getMainSettings(account); }
    private static String keyName(int account, long user) { return PREFIX + account + "_" + user; }
    private static int mask(int account, long user) {
        return user == 0 || owner(account) != user ? 0 : prefs(account).getInt(PREFIX+user,0) & ALL;
    }
    public static boolean enabled(int account, int kind) { return (mask(account, owner(account)) & kind) != 0; }

    public static void setEnabled(int account, int kind, boolean enabled) {
        long user = owner(account);
        if (user == 0 || (kind != DELETED && kind != EDITED)) return;
        synchronized (LOCK) {
            int flags = mask(account,user);
            prefs(account).edit().putInt(PREFIX+user,enabled ? flags|kind : flags&~kind).apply();
        }
        if (!enabled) {
            MessagesStorage.getInstance(account).getStorageQueue().postRunnable(
                () -> clearKind(account,user,kind));
        }
    }

    private static AtomicFile file(int account,long user) {
        return new AtomicFile(new File(ApplicationLoader.applicationContext.getNoBackupFilesDir(),
            keyName(account,user)+".bin"));
    }
    private static KeyStore store() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); return ks;
    }
    private static SecretKey key(int account,long user,boolean create) throws Exception {
        String alias = keyName(account,user);
        KeyStore ks = store();
        SecretKey result = (SecretKey)ks.getKey(alias,null);
        if (result == null && create) {
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).build());
            result = generator.generateKey();
        }
        return result;
    }
    private static ArrayList<Entry> read(int account,long user) throws Exception {
        ArrayList<Entry> entries = new ArrayList<>();
        AtomicFile target = file(account,user);
        byte[] raw;
        try (FileInputStream in = target.openRead(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192]; int n;
            while ((n = in.read(buffer)) != -1) {
                if (out.size()+n > MAX_FILE) throw new IllegalStateException("archive too large");
                out.write(buffer,0,n);
            }
            raw = out.toByteArray();
        } catch (java.io.FileNotFoundException e) {
            if (!target.getBaseFile().exists()) return entries;
            throw e;
        }
        if (raw.length < 29 || raw[0] != 1) throw new IllegalStateException("bad archive");
        SecretKey secret = key(account,user,false);
        if (secret == null) throw new IllegalStateException("missing key");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,secret,new GCMParameterSpec(128,raw,1,12));
        JSONArray array = new JSONArray(new String(cipher.doFinal(raw,13,raw.length-13), StandardCharsets.UTF_8));
        for (int i = 0; i < array.length() && i < LIMIT; i++) entries.add(new Entry(array.getJSONObject(i)));
        return entries;
    }
    private static void prune(ArrayList<Entry> entries) {
        long cutoff = System.currentTimeMillis()-RETENTION;
        entries.removeIf(e -> e.time < cutoff);
        while (entries.size() > LIMIT) entries.remove(entries.size()-1);
    }
    private static void write(int account,long user,ArrayList<Entry> entries) throws Exception {
        AtomicFile target = file(account,user);
        prune(entries);
        if (entries.isEmpty()) { target.delete(); return; }
        JSONArray data = new JSONArray();
        for (Entry e:entries) data.put(e.json());
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(account,user,true));
        byte[] iv = cipher.getIV(), encrypted = cipher.doFinal(data.toString().getBytes(StandardCharsets.UTF_8));
        if (iv.length != 12 || encrypted.length+13 > MAX_FILE) throw new IllegalStateException("archive size");
        FileOutputStream out = target.startWrite();
        try {
            out.write(1); out.write(iv); out.write(encrypted);
            target.finishWrite(out);
        } catch (Exception e) {
            target.failWrite(out);
            throw e;
        }
    }
    private static void clearKind(int account,long user,int kind) {
        synchronized (LOCK) {
            try {
                if (mask(account,user)==0) { erase(account,user); return; }
                ArrayList<Entry> entries = read(account,user);
                entries.removeIf(e -> (e.kind & kind) != 0);
                write(account,user,entries);
            } catch (Exception e) {
                // No plaintext fallback or logging of archived content.
                erase(account,user);
            }
        }
    }
    private static void erase(int account,long user) {
        file(account,user).delete();
        try { store().deleteEntry(keyName(account,user)); } catch (Exception ignored) {}
    }
    public static void forgetOnLogout(int account) {
        long user = owner(account);
        if (user == 0) return;
        synchronized (LOCK) {
            prefs(account).edit().remove(PREFIX+user).apply();
            erase(account,user);
        }
    }
    public static void clear(int account,Runnable done) {
        long user = owner(account);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            synchronized (LOCK) { if (user != 0 && owner(account)==user) erase(account,user); }
            AndroidUtilities.runOnUIThread(done);
        });
    }
    public static void load(int account, Consumer<ArrayList<Entry>> done) {
        long user=owner(account);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            ArrayList<Entry> result = new ArrayList<>();
            synchronized (LOCK) {
                try {
                    if (user != 0 && owner(account)==user) {
                        ArrayList<Entry> stored=read(account,user);
                        int old=stored.size(); prune(stored);
                        if (old!=stored.size()) write(account,user,stored);
                        int flags=mask(account,user);
                        for (Entry e:stored)
                            if ((flags&e.kind)!=0 && eligiblePeer(account,e.dialogId)) result.add(e);
                    }
                } catch (Exception ignored) {}
            }
            AndroidUtilities.runOnUIThread(() -> done.accept(owner(account)==user ? result : new ArrayList<>()));
        });
    }
    private static boolean eligiblePeer(int account,long dialogId) {
        if (dialogId==0 || DialogObject.isEncryptedDialog(dialogId) || dialogId==777000 ||
            dialogId==owner(account)) return false;
        MessagesController controller=MessagesController.getInstance(account);
        TLGen_Dialog dialog=controller.getDialog(dialogId);
        if (dialog == null || dialog.ttl_period != 0 || controller.isPeerNoForwards(dialogId)) return false;
        if (dialogId>0) {
            TLGen_User user=controller.getUser(dialogId);
            // Do not archive service/bot conversations or chats whose protection status is unknown.
            return user!=null && !user.bot && !user.support && controller.getUserFull(dialogId)!=null;
        }
        TLGen_Chat chat=controller.getChat(-dialogId);
        return chat!=null && !chat.noforwards;
    }
    private static boolean ordinaryText(TLRPC.Message m) {
        return m instanceof TLRPC.TL_message && m.id>0 && m.ttl==0 && m.ttl_period==0 &&
            !m.noforwards && !MessageObject.isEphemeral(m) && m.action==null &&
            (m.media==null || m.media instanceof TLRPC.TL_messageMediaEmpty) &&
            m.message!=null && !m.message.trim().isEmpty() && m.message.length()<=4096;
    }
    private static String name(int account,long did) {
        MessagesController c=MessagesController.getInstance(account);
        if (did>0) {
            TLGen_User u=c.getUser(did); return u==null?"":UserObject.getUserName(u);
        }
        TLGen_Chat chat=c.getChat(-did); return chat==null?"":chat.title;
    }
    // On the existing MessagesStorage queue, read only a prior ordinary text row,
    // before the normal server update removes or replaces it.
    private static ArrayList<Entry> prior(int account,long did,ArrayList<Integer> ids,int kind,TLRPC.Message replacement) {
        ArrayList<Entry> entries=new ArrayList<>();
        if (ids==null || ids.isEmpty()) return entries;
        StringBuilder mids=new StringBuilder(); HashSet<Integer> included=new HashSet<>();
        for (Integer id:ids) {
            if (id==null || id<=0 || !included.add(id)) continue;
            if (mids.length()!=0)mids.append(',');
            mids.append(id);
            if (included.size()>=LIMIT) break;
        }
        if (mids.length()==0)return entries;
        SQLiteCursor c=null;
        try {
            c=MessagesStorage.getInstance(account).getDatabase().queryFinalized(
                "SELECT m.uid,m.mid,m.data FROM messages_v2 m JOIN dialogs d ON d.did=m.uid " +
                "WHERE m.ttl=0 AND d.ttl_period=0 AND m.mid IN ("+mids+") AND "+
                (did==0?"m.is_channel=0":"m.uid="+did));
            while (c.next()) {
                long dialog=c.longValue(0); int mid=c.intValue(1);
                if (!eligiblePeer(account,dialog))continue;
                NativeByteBuffer buffer=c.byteBufferValue(2);
                if (buffer==null)continue;
                TLRPC.Message old;
                try { old=TLRPC.Message.TLdeserialize(buffer,buffer.readInt32(false),false); }
                finally { buffer.reuse(); }
                if (!ordinaryText(old) || (replacement!=null &&
                    (!ordinaryText(replacement)||old.message.equals(replacement.message))))continue;
                String chatName=name(account,dialog);
                if (chatName==null || chatName.trim().isEmpty())continue;
                entries.add(new Entry(dialog,mid,kind,old.edit_date!=0 ? old.edit_date : old.date,System.currentTimeMillis(),chatName,old.message));
            }
        } catch (Exception ignored) {} finally { if(c!=null)c.dispose(); }
        return entries;
    }
    private static void append(int account,long user,int kind,ArrayList<Entry> added) {
        if (added.isEmpty())return;
        synchronized (LOCK) {
            if ((mask(account,user)&kind)==0)return;
            try {
                ArrayList<Entry> items=read(account,user);
                for (Entry e:added) {
                    // Deduplicate retransmitted events without merging distinct messages or later versions.
                    if (kind==DELETED) items.removeIf(x -> x.kind==kind && x.dialogId==e.dialogId && x.messageId==e.messageId);
                    else if (items.stream().anyMatch(x -> x.kind==kind && x.dialogId==e.dialogId && x.messageId==e.messageId && x.version==e.version && x.text.equals(e.text))) continue;
                    items.add(0,e);
                }
                write(account,user,items);
            } catch (Exception ignored) {}
        }
    }
    public static void beforeServerDelete(int account,long user,long dialogId,ArrayList<Integer> ids) {
        if ((mask(account,user)&DELETED)!=0)append(account,user,DELETED,prior(account,dialogId,ids,DELETED,null));
    }
    public static void beforeServerEdit(int account,long dialogId,List<TLRPC.Message> replacements) {
        long user=owner(account);
        if ((mask(account,user)&EDITED)==0)return;
        // Enqueue immediately before the existing persistence call, preserving FIFO ordering.
        final ArrayList<TLRPC.Message> copy=new ArrayList<>(replacements);
        MessagesStorage.getInstance(account).getStorageQueue().postRunnable(() -> {
            if ((mask(account,user)&EDITED)==0)return;
            ArrayList<Entry> entries=new ArrayList<>();
            for (TLRPC.Message m:copy) {
                if (!ordinaryText(m))continue;
                ArrayList<Integer> ids=new ArrayList<>();ids.add(m.id);
                entries.addAll(prior(account,dialogId,ids,EDITED,m));
            }
            append(account,user,EDITED,entries);
        });
    }
}
