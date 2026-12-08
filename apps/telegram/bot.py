"""Private-chat educational commands backed by the shared Mindmetr API."""

import os
import time
from uuid import uuid4

import httpx

API = os.environ.get("MINDMETR_API_URL", "http://127.0.0.1:3000/api/v1/")
PUBLIC = "https://neuro.mindmetr.ir"
AUDIENCES = {
    "family": "بیماران و خانواده‌ها",
    "nursing": "پرستاری",
    "intern": "کارورزان پزشکی",
    "resident": "دستیاران روان‌پزشکی",
    "psychiatrist": "روان‌پزشکان",
}


def backend(client, method, path, **kwargs):
    response = client.request(method, path, **kwargs)
    response.raise_for_status()
    return response.json() if response.content else None


def command(client, telegram_id, text):
    name, _, argument = text.partition(" ")
    name = name.split("@")[0]
    argument = argument.strip()
    if name == "/start" and argument:
        backend(client, "POST", "telegram/link", json={"telegram_id": telegram_id, "token": argument})
        return "حساب شما متصل شد. برای دیدن درس‌ها /lessons را بزنید."
    if name == "/lessons":
        page = backend(client, "GET", "content", params={"kind": "lesson", "limit": 10})
        return "\n".join(f"{item['title']}\n{PUBLIC}/lesson/{item['id']}" for item in page["items"]) or "درس منتشرشده‌ای وجود ندارد."
    if name in {"/lesson", "/complete", "/bookmark"} and argument:
        item = backend(client, "GET", f"content/{argument}") if argument.isascii() and argument.replace("-", "").replace("_", "").isalnum() else None
        if not item or item["kind"] != "lesson":
            return "درس پیدا نشد."
        if name == "/lesson":
            return f"{item['title']}\n\n{item['body'][:2600]}\n\n{PUBLIC}/lesson/{item['id']}"
        kind = "progress" if name == "/complete" else "bookmark"
        path = f"telegram/{telegram_id}/sync"
        records = backend(client, "POST", path, json={"events": []})["records"]
        existing = next((record for record in records if record["kind"] == kind and record["item"] == argument), None)
        result = backend(client, "POST", path, json={"events": [{
            "id": uuid4().hex, "kind": kind, "item": argument,
            "value": "complete" if kind == "progress" else "true",
            "base_version": existing["version"] if existing else 0,
        }]})
        return "ثبت شد." if not result["conflicts"] else "این مورد هم‌زمان تغییر کرد. دوباره تلاش کنید."
    if name == "/audience":
        path = f"telegram/{telegram_id}/preferences"
        if argument in AUDIENCES:
            current = backend(client, "PATCH", path, json={"audience": argument})
        elif argument:
            return "یکی از گزینه‌ها را انتخاب کنید: " + "، ".join(AUDIENCES)
        else:
            current = backend(client, "GET", path)
        options = "، ".join(AUDIENCES)
        return f"گروه شما: {AUDIENCES[current['audience']]}\nبرای تغییر، پس از /audience یکی از گزینه‌ها را وارد کنید: {options}"
    if name in {"/progress", "/bookmarks", "/certificates", "/results"}:
        records = backend(client, "POST", f"telegram/{telegram_id}/sync", json={"events": []})["records"]
        if name == "/progress":
            return f"درس‌های تکمیل‌شده: {sum(record['kind'] == 'progress' for record in records)}"
        if name == "/bookmarks":
            lines = [f"{PUBLIC}/lesson/{record['item']}" for record in records
                     if record["kind"] == "bookmark" and record["value"] == "true"]
        elif name == "/certificates":
            lines = [f"{PUBLIC}/module/{record['item']} · {record['value']}" for record in records
                     if record["kind"] == "certificate"]
        else:
            lines = [record["value"] for record in records if record["kind"] == "attempt"]
        return "\n".join(lines[-20:]) or "موردی ثبت نشده است."
    return (
        "مایندمتر نورو\n/lessons — درس‌ها\n/lesson شناسه — باز کردن درس\n"
        "/complete شناسه — ثبت تکمیل\n/bookmark شناسه — نشانک\n/progress — پیشرفت"
        "\n/bookmarks — نشانک‌ها\n/certificates — گواهی‌ها\n/results — نتایج آزمون\n/audience — گروه آموزشی"
        "\nاطلاعات شخصی یا پزشکی خود را در این گفتگو وارد نکنید."
    )


def main():
    token = os.environ["TELEGRAM_BOT_TOKEN"]
    bot_key = os.environ["MINDMETR_BOT_API_KEY"]
    if not token or not bot_key:
        raise SystemExit("Telegram configuration is incomplete")
    offset = 0
    with httpx.Client(base_url=API, headers={"X-Bot-Key": bot_key}, timeout=10) as api, httpx.Client(
        base_url=f"https://api.telegram.org/bot{token}/", timeout=40
    ) as telegram:
        while True:
            try:
                payload = backend(telegram, "POST", "getUpdates", json={"offset": offset, "timeout": 25, "allowed_updates": ["message"]})
                for update in payload["result"]:
                    message = update.get("message", {})
                    text = message.get("text", "")
                    if message.get("chat", {}).get("type") == "private" and text.startswith("/"):
                        try:
                            reply = command(api, str(message["from"]["id"]), text)
                        except httpx.HTTPStatusError as failure:
                            reply = (
                                "ابتدا حساب خود را از برنامه متصل کنید یا شناسه درس را بررسی کنید."
                                if failure.response.status_code < 500 else "سرویس موقتاً در دسترس نیست."
                            )
                        backend(telegram, "POST", "sendMessage", json={
                            "chat_id": message["chat"]["id"], "text": reply,
                            "link_preview_options": {"is_disabled": True},
                        })
                    offset = update["update_id"] + 1
            except (httpx.HTTPError, KeyError, ValueError):
                time.sleep(5)


if __name__ == "__main__":
    main()
