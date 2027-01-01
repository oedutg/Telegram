#!/usr/bin/env python3
"""Verify explicit Saved Messages action uses normal live-message APIs."""
from pathlib import Path

root = Path(__file__).resolve().parents[1]
src = (root / "TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java").read_text()
gate = src.split("private boolean ultraTelCanSaveOwnLiveMessage(", 1)[1].split(
    "private boolean ultraTelCanSaveOwnLiveGroup(", 1)[0]
group = src.split("private boolean ultraTelCanSaveOwnLiveGroup(", 1)[1].split(
    "private void processSelectedOption(", 1)[0]
action = src.split("case OPTION_ULTRATEL_SAVE_COPY: {", 1)[1].split(
    "case OPTION_ULTRATEL_EDIT_AND_SEND: {", 1)[0]
menu = src.split("public void fillMessageMenu(", 1)[1].split(
    "private boolean showWelcomeMessageRevertOption(", 1)[0]
assert src.count("OPTION_ULTRATEL_SAVE_COPY = 100504") == 1
for expected in (
    "self == 0", "dialog_id == self", "chatMode != MODE_DEFAULT",
    "currentEncryptedChat != null", "isPeerNoForwards()", "isFrozen()",
    "message.getDialogId() != dialog_id", "message.getId() <= 0", "message.deleted",
    "!message.isOutOwner()", "message.getSenderId() != self", "!message.isSent()",
    "message.isEphemeral()", "message.messageOwner.noforwards",
    "message.messageOwner.ttl != 0", "message.messageOwner.ttl_period != 0",
    "message.messageOwner.action != null", "MessageObject.TYPE_PAID_MEDIA",
    "!message.canForwardMessage()", "MessageObject.isSecretMedia(message.messageOwner)",
    "message.messageOwner.media.ttl_seconds != 0", "restriction_reason",
    "messagesDict[0].get(message.getId())", "live != null && !live.deleted",
):
    assert expected in gate, expected
assert "if (!ultraTelCanSaveOwnLiveMessage(message)) return false;" in group
assert "if (!ultraTelCanSaveOwnLiveMessage(item)) return false;" in group
assert "ultraTelCanSaveOwnLiveGroup(selectedObject, selectedObjectGroup)" in action
assert "getSendMessagesHelper().sendMessage(originals, self, false, false, true, 0, 0L)" in action
assert "options.contains(OPTION_FORWARD) || options.contains(OPTION_ULTRATEL_DIRECT_FORWARD)" in menu
assert "ultraTelCanSaveOwnLiveGroup(selectedObject, selectedObjectGroup)" in menu
assert "options.add(index, OPTION_ULTRATEL_SAVE_COPY)" in menu
assert "R.drawable.outline_saved_24" in menu
for forbidden in ("UltraTelMessageHistory.", "beforeServerDelete(", "sendRequest(", "deleteMessages("):
    assert forbidden not in gate + group + action, forbidden
print("Saved copy contract OK: explicit native forwarding of own live messages, selection and protection checks.")
