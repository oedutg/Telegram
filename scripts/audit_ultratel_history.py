#!/usr/bin/env python3
"""Source contract checks; actual Android behavior requires an instrumented device."""
from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
base=root/'TMessagesProj/src/main'
controller=(base/'java/org/telegram/messenger/MessagesController.java').read_text()
history=(base/'java/org/telegram/messenger/UltraTelMessageHistory.java').read_text()
ui=(base/'java/org/telegram/ui/UltraTelMessageHistoryActivity.java').read_text()
media=(base/'java/org/telegram/messenger/UltraTelHistoryMedia.java').read_text()
provider=(base/'res/xml/provider_paths.xml').read_text()
# The normal Telegram queue keeps its existing edit/delete calls.
assert 'UltraTelMessageHistory.beforeServerEdit(currentAccount, editingMessages.keyAt(b), messagesRes.messages);\n                getMessagesStorage().putMessages' in controller
assert 'UltraTelMessageHistory.beforeServerDelete(currentAccount, historyOwner, key, arrayList);\n                    ArrayList<Long> dialogIds = getMessagesStorage().markMessagesAsDeleted' in controller
assert 'UltraTelMessageHistory.forgetOnLogout(currentAccount);\n        getUserConfig().clearConfig();' in controller
assert controller.count('UltraTelMessageHistory.beforeServerDelete(')==2
push=controller.split('protected void deleteMessagesByPush(',1)[1].split('public void checkChatInviter',1)[0]
assert push.index('getStorageQueue().postRunnable') < push.index('UltraTelMessageHistory.beforeServerDelete') < push.index('getMessagesStorage().deletePushMessages') < push.index('markMessagesAsDeleted')
assert 'if (dialogId > 0 && channelId == 0)' in push
assert 'getUserConfig().getClientUserId()' in push
assert controller.count('UltraTelMessageHistory.beforeServerEdit(')==1
for marker in ('m.ttl!=0','m.ttl_period!=0','m.noforwards','MessageObject.isEphemeral(m)',
               'm.uid>0','dialogId>=0','dialogId<=0 || (mask(account,user)&EDITED)==0',
               'm.media instanceof TLRPC.TL_messageMediaEmpty','DialogObject.isEncryptedDialog(dialogId)',
               'm.media.ttl_seconds!=0','MessageObject.isSecretMedia(m)','m.media.document.key==null',
               'd.ttl_period=0','full.noforwards_peer_enabled','full.noforwards_my_enabled','full.ttl_period!=0','storage.loadUserInfos(ids)','storage.getUser(dialogId)',
               'getNoBackupFilesDir()','AES/GCM/NoPadding','AndroidKeyStore','LIMIT = 500','RETENTION = 30L',
               'prefs(account).getInt(PREFIX+user,0)','owner(account) != user'):
    assert marker in history, marker
assert '!user.bot' not in history, 'Private bot dialogs must be eligible'
assert 'getUserSync(' not in history, 'Storage queue must never wait on itself'
assert history.count('eligiblePeerOnStorage(account,')==4
assert 'entry.mediaReference=UltraTelHistoryMedia.reference(old)' in history
assert 'if(candidate==null && !entry.mediaReference.isEmpty())' in history
assert 'kind==DELETED && items.stream().anyMatch' in history
for forbidden in ('sendRequest(', 'Log.d(', 'FileLog.', 'HttpURLConnection', 'getExternalStorageDirectory'):
    assert forbidden not in history, forbidden
assert 'setCurrentAccount(account);' in ui and 'getListViewForSimpleGlass()' in ui
for marker in ('MEDIA = 4','(mask(account,user)&MEDIA)!=0','UltraTelHistoryMedia.capture','UltraTelHistoryMedia.open'):
    assert marker in history, marker
for marker in ('getInstance(account).getFileDatabase().getPath','source.length()!=expected','getCanonicalPath()',
               'FILE_LIMIT=50L*1024*1024','TOTAL_LIMIT=250L*1024*1024','AES/GCM/NoPadding',
               'getNoBackupFilesDir()','getCacheDir()','cipher.doFinal()','total!=size+16','clearPreview'):
    assert marker in media, marker
for forbidden in ('sendRequest(', 'HttpURLConnection', 'getExternalStorageDirectory', 'document.localPath', 'attachPath', 'requestReference('):
    assert forbidden not in media, forbidden
assert 'path="ultratel_history_preview/"' in provider and 'AndroidUtilities.openForView(result.file,result.file.getName(),entry.mime,getParentActivity(),null,true)' in ui
assert media.count('loader.loadFile(')==2
assert 'loader.loadFile(doc,null,FileLoader.PRIORITY_NORMAL,1)' in media
assert 'loader.loadFile(image,null,"jpg",FileLoader.PRIORITY_NORMAL,1)' in media
assert media.count('if(!allowDownload)return new RefResult(null,null);')==2
assert 'if(e.hasReference())' in history and 'UltraTelHistoryMedia.openReference(account,e.mediaReference,allowDownload,completed,completedName)' in history
assert 'NotificationCenter.fileLoaded' in ui and 'open(e,false)' in ui and 'open(e,true)' in ui
assert 'R.string.PrivateChats' in ui
keys={'UltraTelHistoryTitle','UltraTelHistoryDeleted','UltraTelHistoryEdited','UltraTelHistoryInfo','UltraTelHistoryMedia'}
paths=list((base/'res').glob('values*/ultratel_ghost.xml'))
assert len(paths)==71
for path in paths:
    nodes=ET.parse(path).getroot().findall('string')
    names={node.attrib['name'] for node in nodes}
    assert len(nodes)==len(names)==17 and keys <= names, path
    for node in nodes:
        assert node.text and 'LOC_ERR' not in node.text, path
print('Local history source contract OK: opt-in, protected content exclusions, identity, encrypted local media archive, private chats including bots, manual valid references and 71 locales.')

# In-chat rendering uses a separate readonly wrapper; never inserts archive copies into live messages.
chat=(base/'java/org/telegram/ui/ChatActivity.java').read_text()
cell=(base/'java/org/telegram/ui/Cells/UltraTelDeletedMessageCell.java').read_text()
notification=(base/'java/org/telegram/messenger/NotificationCenter.java').read_text()
rowtype=(base/'java/org/telegram/ui/Cells/Messages/ChatItemType.java').read_text()
assert 'e.dialogId==onlyDialog && e.kind==DELETED' in history
assert 'return enabled(account,DELETED) && eligiblePeer(account,dialogId)' in history
assert 'ultraTelHistoryChanged = totalEvents++' in notification
assert 'ULTRATEL_LOCAL_HISTORY;' in rowtype
local=chat.split('    // Local deleted messages are separate, read-only RecyclerView rows.',1)[1].split('    @Override\n    public void didReceivedNotification',1)[0]
for marker in ('chatMode==MODE_DEFAULT','dialog_id>0','currentUser.id==dialog_id','currentEncryptedChat==null',
               '!isThreadChat()','!isTopic','!isReport()','!isClearingHistory()',
               'ultraTelHistoryOwner==getUserConfig().getClientUserId()',
               'UltraTelMessageHistory.loadDeletedForChat(currentAccount,peer,rows',
               'e.dialogId!=peer','messagesDict[0].get(e.messageId)!=null','generation!=ultraTelHistoryGeneration'):
    assert marker in local, marker
for forbidden in ('messages.add(', 'messagesDict[0].put(', 'new MessageObject(', 'sendRequest(', 'markDialogAsRead'):
    assert forbidden not in local, forbidden
assert 'UltraTelHistoryPlacement.anchor(ids,dates,groups,entry.messageId,entry.sentAt' in chat
assert 'ultraTelDisplayToNative[display]=-1' in chat
assert 'bindNativeViewHolder(holder,nativePosition(position));' in chat
assert 'return Long.MIN_VALUE+local.messageId;' in chat
assert 'entry.sentAt=old.date; entry.outgoing=old.out;' in history
assert 'if (ultraTelFullUpdate()) return;' in chat
assert 'nativeMessageIndex(position)' in chat
assert 'ultraTelLocalCount' not in chat
assert 'holder.itemView instanceof UltraTelDeletedMessageCell' in chat
assert 'ultraTelOpenHistoryMedia(e,true)' in chat and 'ultraTelOpenHistoryMedia(entry,false,file,name)' in chat
assert 'R.drawable.msg_delete' in cell and 'R.string.UltraTelHistoryDeleted' in cell
assert 'entry.sentAt*1000L' in cell and 'entry.outgoing?Gravity.RIGHT:Gravity.LEFT' in cell
assert 'UltraTelHistoryTitle' not in cell
assert 'attachment.setOnClickListener(null)' in cell
assert 'new MessageObject(' not in cell and 'sendRequest(' not in cell
print('UltraTel in-chat deleted archive rows OK: chronological position, original time, local-only, icon, explicit media open.')
# Exercise the real placement function if the runner has a Java compiler.
import shutil, subprocess, tempfile
if shutil.which('javac') and shutil.which('java'):
    with tempfile.TemporaryDirectory() as tmp:
        src=base/'java/org/telegram/messenger/UltraTelHistoryPlacement.java'
        test=root/'scripts/UltraTelHistoryPlacementTest.java'
        subprocess.run(['javac','-d',tmp,str(src),str(test)],check=True)
        subprocess.run(['java','-cp',tmp,'UltraTelHistoryPlacementTest'],check=True)
else:
    print('Java placement test pending: JDK not available in this environment.')

# Execute the exact shared admission policy and real SQL row-selection query.
import sqlite3, re
query=re.search(r'"(SELECT m.uid,m.mid,m.data FROM messages_v2 m JOIN dialogs d ON d.did=m.uid )"\s*\+\s*"([^"]+)"',history)
assert query, 'Capture query missing'
db=sqlite3.connect(':memory:')
db.executescript('CREATE TABLE dialogs(did INTEGER PRIMARY KEY, ttl_period INTEGER); CREATE TABLE messages_v2(uid INTEGER,mid INTEGER,data TEXT,ttl INTEGER,is_channel INTEGER);')
db.executemany('INSERT INTO dialogs VALUES (?,?)',[(11,0),(12,0),(13,10),(-14,0),(15,0)])
db.executemany('INSERT INTO messages_v2 VALUES (?,?,?,?,?)',[(11,101,'private',0,0),(12,102,'bot',0,0),(13,103,'ttl chat',0,0),(-14,104,'group',0,0),(15,105,'ttl message',10,0),(15,106,'channel flag',0,1)])
# Both native paths use prior(): MTProto has did=0; push scopes the peer.
# Use the actual query prefix up to the Java dynamic message ID list.
prefix=query.group(1)+query.group(2)
assert prefix.endswith('m.mid IN (')
common=prefix+'101,102,103,104,105,106) AND '
assert list(db.execute(common+'m.is_channel=0'))==[(11,101,'private'),(12,102,'bot')]
assert list(db.execute(common+'m.is_channel=0 AND m.uid=11'))==[(11,101,'private')]
db.execute('DELETE FROM messages_v2 WHERE uid=11 AND mid=101')
assert list(db.execute(common+'m.is_channel=0 AND m.uid=11'))==[]
print('SQLite capture selection: ordinary private and bot rows, TTL/group/channel exclusions, push before deletion OK.')
if shutil.which('javac') and shutil.which('java'):
    with tempfile.TemporaryDirectory() as tmp:
        src=base/'java/org/telegram/messenger/UltraTelHistoryPeerPolicy.java'
        test=root/'scripts/UltraTelHistoryPeerPolicyTest.java'
        subprocess.run(['javac','-d',tmp,str(src),str(test)],check=True)
        subprocess.run(['java','-cp',tmp,'org.telegram.messenger.UltraTelHistoryPeerPolicyTest'],check=True)
else:
    raise RuntimeError('JDK required for peer-policy regression test')

# Archived media displays an actual preview or attachment card, without changing capture or transfers.
presentation=(base/'java/org/telegram/messenger/UltraTelHistoryPresentation.java').read_text()
assert 'entry.loadPreview(preview->' in cell and 'thumbnail.setImageBitmap(preview.thumbnail)' in cell
assert 'generation!=bound' in cell and 'thumbnail.setImageDrawable(null)' in cell
assert 'documentRow.setOnClickListener(v->open.run())' in cell
assert 'artwork.setOnClickListener(v->open.run())' in cell
assert 'R.drawable.msg_delete' in cell and 'entry.sentAt*1000L' in cell
pre=media.split('static UltraTelMessageHistory.MediaPreview preview(',1)[1].split('private static File directory(',1)[0]
assert 'openReference(account,encoded,false)' in pre
assert 'loadFile(' not in pre and 'requestReference(' not in pre
assert 'ImageLoader.getStrippedPhotoBitmap' in pre and 'decodeThumbnail(cached,null)' in pre
assert 'getScaledFrameAtTime' in pre and 'local.length()<=FILE_LIMIT' in pre
loader=history.split('private static void loadPreview(',1)[1].split('public static final class OpenResult',1)[0]
for marker in ('e.previewAccount','e.previewOwner','owner(account)!=user','(mask(account,user)&(DELETED|MEDIA))==(DELETED|MEDIA)','eligiblePeerOnStorage','canShowDeletedInChat'):
    assert marker in loader, marker
assert 'UltraTelHistoryMedia.open(' not in loader
with tempfile.TemporaryDirectory() as tmp:
    src=base/'java/org/telegram/messenger/UltraTelHistoryPresentation.java'
    test=root/'scripts/UltraTelHistoryPresentationTest.java'
    subprocess.run(['javac','-d',tmp,str(src),str(test)],check=True)
    subprocess.run(['java','-cp',tmp,'org.telegram.messenger.UltraTelHistoryPresentationTest'],check=True)
print('Archived media layout contract OK: local thumbnails, bounded decoding, read-only cards, explicit open and recycled cell protection.')

# Native archived presentation: keep the complete bounded TL payload encrypted,
# do not insert it into the live list, and never perform stale callbacks.
native=(base/'java/org/telegram/ui/Cells/ChatMessageCell.java').read_text()
assert 'entry.presentation=snapshot(old)' in history
assert 'm.serializeToStream(data)' in history and 'TLRPC.Message.TLdeserialize(data' in history
assert 'original.id != e.messageId' in history and 'original.date != e.sentAt' in history
assert 'MessageObject.getDialogId(original) != e.dialogId' in history
assert 'e.previewAccount != account' in history and 'e.previewOwner != owner(account)' in history
assert 'presentationBudget=2*1024*1024' in history
assert 'copy.loadingCancelled = true' in history
assert 'original.attachPath = ""' in history and 'original.replyMessage = null' in history
assert 'new ChatMessageCell(getContext(),account,false,null,resourcesProvider)' in cell
assert 'renderer.setMessageObject(original,null,false,false,false)' in cell
assert 'canPerformActions() { return false; }' in cell
assert 'onInterceptTouchEvent(MotionEvent event)' in cell and 'insideNativeMedia' in cell
assert 'getBackgroundHeight()' in cell and 'nativeCell.getPhotoImage().isInsideImage(x,y)' in cell
assert 'super.setImageBitmap(ultraTelArchiveBitmap)' in native
for guard in ('fileAttach(boolean checkUI, final MessageObject messageObject)',
              'fileDetach(MessageObject messageObject)', 'cancelLoading(MessageObject messageObject)',
              'checkVideoPlayback(boolean allowStart, Bitmap thumb)', 'requestPkPass(MessageObject messageObject)',
              'didSetImage(ImageReceiver imageReceiver, boolean set, boolean thumb, boolean memCache)'):
    assert guard+' {\n        if (ultraTelArchiveMode) return;' in native, guard
assert 'if (ultraTelArchiveMode) return false;' in native
assert 'trash.setTint(getThemedColor(Theme.key_chat_sentError))' in native
assert 'PhotoViewer.SELECT_TYPE_NO_SELECT' in local and 'new MediaController.PhotoEntry(' in local
assert 'viewer.openPhotoForSelect(local,0' in local and 'willHidePhotoViewer()' in local
assert 'completedFile(completed,completedName,filename' in media
assert 'expectedName.equals(file.getName())' in media and 'completeFile(file,expectedSize,Long.MAX_VALUE)' in media
print('Native archive source contract OK: bounded metadata, detached renderer, inert buttons, locally verified viewer, completion path.')

# Local context menu only: no callback, delete-for-everyone or server action.
assert 'archiveGesture.onTouchEvent(event)' in cell and 'onLongPress(MotionEvent e)' in cell
assert 'AndroidUtilities.addToClipboard(entry.text)' in local
assert 'UltraTelMessageHistory.removeLocalEntry(currentAccount,entry' in local
assert 'getString(R.string.Delete)+" · "+getString(R.string.UltraTelHistoryTitle)' in local
removed=history.split('public static void removeLocalEntry(',1)[1].split('public static boolean canShowDeletedInChat',1)[0]
for marker in ('selected.previewAccount!=account','selected.previewOwner!=user','owner(account)==user',
               'e.dialogId==selected.dialogId','e.messageId==selected.messageId','e.time==selected.time','e.version==selected.version',
               'write(account,user,entries)','historyChanged(account,user)'):
    assert marker in removed, marker
assert 'deleteMessages(' not in removed and 'sendRequest(' not in removed
print('Local context menu: clipboard, open, confirmed archive-only deletion and account isolation.')

assert 'attempt==ultraTelMediaAttempt' in local and 'pending.equals(ultraTelHistoryFile)' in local
assert 'UltraTelMessageHistory.openMedia(currentAccount,entry,false,cached->' in local

# Full native video streaming path, no waiting for a complete file or stale-message refresh.
stream=(base/'java/org/telegram/messenger/FileStreamLoadOperation.java').read_text()
loadop=(base/'java/org/telegram/messenger/FileLoadOperation.java').read_text()
viewer=(base/'java/org/telegram/ui/PhotoViewer.java').read_text()
assert 'result.file==null && allowDownload && preferStream && e.kind==DELETED' in history
assert 'UltraTelHistoryMedia.streamFor(account,user,e.mediaReference)' in history
assert 'new OpenResult(null,false,null,offer)' in history
assert 'UltraTelHistoryStreamPolicy.canStream(SharedConfig.streamMedia' in media
offer=media.split('static UltraTelMessageHistory.StreamOffer streamFor(',1)[1].split('/** Recreate a bounded preview',1)[0]
for marker in ('getClientUserId()!=user','media.ttl_seconds!=0','media.spoiler','doc.key!=null',
    'doc.file_reference.length==0','MessageObject.isVideoDocument(doc)','prepareArchiveUri(account,user,doc)'):
    assert marker in offer,marker
assert 'loadFile(' not in offer and 'requestReference(' not in offer
assert 'viewer.openPhotoForUltraTelArchive(item,offer.uri)' in local
assert 'return openPhotoForSelect(items,0,SELECT_TYPE_NO_SELECT,false' in viewer
assert 'new UltraTelArchiveVideoProvider(streamUri),null' in viewer
assert 'videoPath = placeProvider instanceof UltraTelArchiveVideoProvider ? null' in viewer
assert 'uri=((UltraTelArchiveVideoProvider)placeProvider).streamUri' in viewer
assert 'isStreaming=true;' in viewer
assert 'preparePlayer(videoUrises, uri, true, false' in viewer
assert 'parentObject = ultraTelArchiveStream ? null' in stream
assert 'UserConfig.getInstance(currentAccount).getClientUserId()==ultraTelArchiveOwner' in stream
assert 'loadOperation.isTerminalFailure()' in stream and 'wait.await(30,TimeUnit.SECONDS)' in stream
assert 'state==stateFailed || state==stateCanceled || state==stateCancelling' in loadop
prepare=stream.split('static Uri prepareArchiveUri(',1)[1].split('public static Uri prepareUri(',1)[0]
assert 'getFileReference(' not in prepare and 'requestReference(' not in prepare
assert 'document.file_reference.length>4096' in prepare
assert 'appendQueryParameter("archive","1")' in prepare
assert 'currentPlayingVideoFile=null;' in viewer
with tempfile.TemporaryDirectory() as tmp:
    src=base/'java/org/telegram/messenger/UltraTelHistoryStreamPolicy.java'
    test=root/'scripts/UltraTelHistoryStreamPolicyTest.java'
    subprocess.run(['javac','-d',tmp,str(src),str(test)],check=True)
    subprocess.run(['java','-cp',tmp,'org.telegram.messenger.UltraTelHistoryStreamPolicyTest'],check=True)
print('Archive streaming contract: native preferences, explicit tap, original reference, isolated player, bounded failure.')
