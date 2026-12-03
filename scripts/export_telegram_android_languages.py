#!/usr/bin/env python3
"""Export the live Android language catalog. No login or persistent session required."""
import asyncio
import json
import os
from pathlib import Path
from datetime import datetime, timezone
from telethon import TelegramClient, functions
from telethon.sessions import MemorySession

async def main():
    api_id = int(os.environ["TELEGRAM_API_ID"])
    api_hash = os.environ["TELEGRAM_API_HASH"]
    client = TelegramClient(MemorySession(), api_id, api_hash)
    await client.connect()
    try:
        languages = await client(functions.langpack.GetLanguagesRequest(lang_pack="android"))
        rows = [{"lang_code": x.lang_code, "name": x.name,
                 "native_name": x.native_name, "official": bool(x.official),
                 "base_lang_code": x.base_lang_code, "plural_code": x.plural_code}
                for x in languages]
        if not rows or not any(x["official"] for x in rows):
            raise RuntimeError("Empty or invalid Android language catalog")
        path = Path(__file__).resolve().parents[1] / "localization/telegram-android-official.json"
        path.write_text(json.dumps({"source": "langpack.getLanguages:android",
                                    "fetched_at": datetime.now(timezone.utc).isoformat(),
                                    "languages": rows}, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print(f"{len(rows)} returned; {sum(x['official'] for x in rows)} official. Saved {path}")
    finally:
        await client.disconnect()

if __name__ == "__main__":
    asyncio.run(main())
