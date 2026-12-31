#!/usr/bin/env python3
"""Source contract checks; actual Android behavior requires an instrumented device."""
from pathlib import Path
import xml.etree.ElementTree as ET

root=Path(__file__).resolve().parents[1]
base=root/'TMessagesProj/src/main'
controller=(base/'java/org/telegram/messenger/MessagesController.java').read_text()
history=(base/'java/org/telegram/messenger/UltraTelMessageHistory.java').read_text()
ui=(base/'java/org/telegram/ui/UltraTelMessageHistoryActivity.java').read_text()
# The normal Telegram queue keeps its existing edit/delete calls.
assert 'UltraTelMessageHistory.beforeServerEdit(currentAccount, editingMessages.keyAt(b), messagesRes.messages);\n                getMessagesStorage().putMessages' in controller
assert 'UltraTelMessageHistory.beforeServerDelete(currentAccount, historyOwner, key, arrayList);\n                    ArrayList<Long> dialogIds = getMessagesStorage().markMessagesAsDeleted' in controller
assert 'UltraTelMessageHistory.forgetOnLogout(currentAccount);\n        getUserConfig().clearConfig();' in controller
assert controller.count('UltraTelMessageHistory.beforeServerDelete(')==1
assert controller.count('UltraTelMessageHistory.beforeServerEdit(')==1
for marker in ('m.ttl==0','m.ttl_period==0','!m.noforwards','!MessageObject.isEphemeral(m)',
               'm.media instanceof TLRPC.TL_messageMediaEmpty','DialogObject.isEncryptedDialog(dialogId)',
               'd.ttl_period=0','isPeerNoForwards(dialogId)','user!=null && !user.bot','dialogId==777000',
               'getNoBackupFilesDir()','AES/GCM/NoPadding','AndroidKeyStore','LIMIT = 500','RETENTION = 30L',
               'prefs(account).getInt(PREFIX+user,0)','owner(account) != user'):
    assert marker in history, marker
for forbidden in ('sendRequest(', 'Log.d(', 'FileLog.', 'HttpURLConnection', 'getExternalStorageDirectory'):
    assert forbidden not in history, forbidden
assert 'setCurrentAccount(account);' in ui and 'getListViewForSimpleGlass()' in ui
keys={'UltraTelHistoryTitle','UltraTelHistoryDeleted','UltraTelHistoryEdited','UltraTelHistoryInfo'}
paths=list((base/'res').glob('values*/ultratel_ghost.xml'))
assert len(paths)==71
for path in paths:
    nodes=ET.parse(path).getroot().findall('string')
    names={node.attrib['name'] for node in nodes}
    assert len(nodes)==len(names)==16 and keys <= names, path
    for node in nodes:
        assert node.text and 'LOC_ERR' not in node.text, path
print('Local history source contract OK: opt-in, protected content exclusions, identity, encrypted archive, 71 locales.')
