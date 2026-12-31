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
assert controller.count('UltraTelMessageHistory.beforeServerDelete(')==1
assert controller.count('UltraTelMessageHistory.beforeServerEdit(')==1
for marker in ('m.ttl!=0','m.ttl_period!=0','m.noforwards','MessageObject.isEphemeral(m)',
               'dialogId<=0','m.uid>0','dialogId>=0','dialogId<=0 || (mask(account,user)&EDITED)==0',
               'm.media instanceof TLRPC.TL_messageMediaEmpty','DialogObject.isEncryptedDialog(dialogId)',
               'm.media.ttl_seconds!=0','MessageObject.isSecretMedia(m)','m.media.document.key==null',
               'd.ttl_period=0','isPeerNoForwards(dialogId)','return user!=null && !user.support && controller.getUserFull(dialogId)!=null','dialogId==777000',
               'getNoBackupFilesDir()','AES/GCM/NoPadding','AndroidKeyStore','LIMIT = 500','RETENTION = 30L',
               'prefs(account).getInt(PREFIX+user,0)','owner(account) != user'):
    assert marker in history, marker
assert '!user.bot' not in history, 'Private bot dialogs must be eligible'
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
assert 'if(e.hasReference())' in history and 'UltraTelHistoryMedia.openReference(account,e.mediaReference,allowDownload)' in history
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
