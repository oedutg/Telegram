#!/usr/bin/env python3
"""Regression checks: deleted-message feature removed; edited history preserved."""
from pathlib import Path
import subprocess
import shutil
import tempfile

root = Path(__file__).resolve().parents[1]
base = root / "TMessagesProj/src/main/java/org/telegram"
history = (base / "messenger/UltraTelMessageHistory.java").read_text()
controller = (base / "messenger/MessagesController.java").read_text()
app = (base / "messenger/ApplicationLoader.java").read_text()
ui = (base / "ui/UltraTelMessageHistoryActivity.java").read_text()
chat = (base / "ui/ChatActivity.java").read_text()
cell = (base / "ui/Cells/ChatMessageCell.java").read_text()
viewer = (base / "ui/PhotoViewer.java").read_text()
media = (base / "messenger/UltraTelHistoryMedia.java").read_text()
for forbidden in ("beforeServerDelete", "UltraTelMessageHistory.DELETED", "loadDeletedForChat"):
    assert forbidden not in history + controller + ui + chat, forbidden
assert "ALL = EDITED | MEDIA" in history
assert "e.kind != EDITED" in history
assert "kind!=EDITED || added.isEmpty()" in history
assert "kind!=EDITED || replacement==null" in history
assert "e.kind==EDITED && (flags&e.kind)!=0" in history
assert "removeLegacyDeletedHistory(a)" in app
migration = history.split("public static void removeLegacyDeletedHistory(", 1)[1].split(
    "public static void forgetOnLogout(", 1)[0]
for required in ("owner(account)!=user", "prune(entries)", "write(account,user,entries)",
                 "pruneAssets(account,user,entries)", "UltraTelHistoryMedia.clearPreview(account,user)",
                 "putInt(PREFIX+user,mask(account,user))", "putBoolean(migrationKey,true)"):
    assert required in migration, required
assert "UltraTelMessageHistory.beforeServerEdit" in controller
assert "UltraTelMessageHistory.EDITED" in ui
assert "UltraTelHistoryDeleted" not in ui
assert "rows.removeIf(e -> e.kind!=UltraTelMessageHistory.EDITED)" in ui
assert "UltraTelDeletedMessageCell" not in chat
assert "ultraTelHistoryRows" not in chat
assert "ultraTelArchiveMode" not in cell
assert "UltraTelArchiveVideoProvider" not in viewer
assert "UltraTelHistoryStreamPolicy" not in media
assert not (base / "ui/Cells/UltraTelDeletedMessageCell.java").exists()
assert not (base / "messenger/UltraTelHistoryStreamPolicy.java").exists()
assert "OPTION_ULTRATEL_EDIT_AND_SEND" in chat
assert "OPTION_ULTRATEL_DIRECT_FORWARD" in chat
assert "OPTION_ULTRATEL_SAVE_COPY" not in chat
print("Deleted message feature removed: no capture, UI or media playback path. Edit history and native menus retained.")
if shutil.which("javac") and shutil.which("java"):
    with tempfile.TemporaryDirectory() as tmp:
        src = base / "messenger/UltraTelHistoryPeerPolicy.java"
        test = root / "scripts/UltraTelHistoryPeerPolicyTest.java"
        subprocess.run(["javac", "-d", tmp, str(src), str(test)], check=True)
        subprocess.run(["java", "-cp", tmp, "org.telegram.messenger.UltraTelHistoryPeerPolicyTest"], check=True)
