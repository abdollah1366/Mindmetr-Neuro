import hashlib
import hmac
import json
import os
import secrets
import sqlite3
import time
from contextlib import asynccontextmanager, contextmanager
from pathlib import Path
from typing import Annotated, Literal

from fastapi import Depends, FastAPI, Header, HTTPException, Query
from fastapi.exceptions import RequestValidationError
from fastapi.responses import FileResponse, JSONResponse
from pydantic import BaseModel, Field

Audience = Literal["family", "nursing", "intern", "resident", "psychiatrist"]
Kind = Literal["module", "chapter", "lesson", "quiz", "flashcard", "case", "checklist", "reference", "faq", "assessment"]
LearningKind = Literal["bookmark", "progress", "attempt"]
Slug = Annotated[str, Field(pattern=r"^[a-zA-Z0-9_-]{1,100}$")]
PUBLIC = """
    SELECT r.* FROM revision r WHERE state = 'published'
    AND version = (SELECT max(version) FROM revision WHERE id = r.id AND state = 'published')
"""


@contextmanager
def database(write=False):
    conn = sqlite3.connect(os.getenv("MINDMETR_DB", "mindmetr.sqlite3"), timeout=15)
    conn.row_factory = sqlite3.Row
    try:
        conn.execute("PRAGMA foreign_keys = ON")
        if write:
            conn.execute("BEGIN IMMEDIATE")
        with conn:
            yield conn
    finally:
        conn.close()


def migrate():
    with database() as conn:
        conn.execute("PRAGMA journal_mode = WAL")
        conn.execute("CREATE TABLE IF NOT EXISTS migration (name TEXT PRIMARY KEY)")
    for file in sorted(Path(__file__).with_name("migrations").glob("*.sql")):
        with database(True) as conn:
            if conn.execute("SELECT 1 FROM migration WHERE name = ?", (file.name,)).fetchone():
                continue
            for statement in file.read_text().split(";"):
                if statement.strip():
                    conn.execute(statement)
            conn.execute("INSERT INTO migration VALUES (?)", (file.name,))


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


def password_hash(password, salt=None):
    salt = salt or secrets.token_hex(16)
    return salt + "$" + hashlib.scrypt(password.encode(), salt=bytes.fromhex(salt), n=16384, r=8, p=1).hex()


@asynccontextmanager
async def lifespan(_):
    migrate()
    yield


app = FastAPI(title="Mindmetr Neuro", version="1.0.0", lifespan=lifespan, openapi_url="/api/v1/openapi.json")
API = "/api/v1"


@app.exception_handler(RequestValidationError)
async def invalid_request(_, __):
    return JSONResponse(status_code=422, content={"detail": "Request validation failed"})


class Credentials(BaseModel):
    username: Annotated[str, Field(min_length=3, max_length=80, pattern=r"^[a-zA-Z0-9_.-]+$")]
    password: Annotated[str, Field(min_length=12, max_length=128)]


class Registration(Credentials):
    audience: Audience
    consent: Literal["2026-01"]


class Tokens(BaseModel):
    access_token: str
    refresh_token: str
    account_id: str


class Refresh(BaseModel):
    refresh_token: str


class Profile(BaseModel):
    id: str
    username: str
    role: str
    audience: Audience
    consent: str | None


class Preferences(BaseModel):
    audience: Audience
    consent: Literal["2026-01"] | None


class ContentInput(BaseModel):
    id: Slug
    kind: Kind
    parent_id: Slug | None = None
    title: Annotated[str, Field(min_length=1, max_length=240)]
    title_en: Annotated[str, Field(max_length=240)] = ""
    body: Annotated[str, Field(max_length=200000)]
    body_en: Annotated[str, Field(max_length=200000)] = ""
    audiences: Annotated[list[Audience], Field(max_length=5)] = []


class EditorialInput(ContentInput):
    correct_option: Annotated[int, Field(ge=0, le=49)] | None = None


class Content(ContentInput):
    version: int
    state: str


class EditorialRevision(Content):
    correct_option: int | None = None


class ContentPage(BaseModel):
    items: list[Content]
    next_offset: int | None


class LearningEvent(BaseModel):
    id: Slug
    item: Slug
    kind: LearningKind
    value: Annotated[str, Field(max_length=1024)]
    base_version: Annotated[int, Field(ge=0)] = 0


class LearningRecord(BaseModel):
    item: str
    kind: str
    value: str
    version: int


class SyncRequest(BaseModel):
    events: Annotated[list[LearningEvent], Field(max_length=100)]


class SyncResult(BaseModel):
    records: list[LearningRecord]
    accepted: list[str]
    conflicts: list[str]


class LinkCode(BaseModel):
    token: str
    expires_in: int


class TelegramPreferences(BaseModel):
    audience: Audience


class LinkRequest(BaseModel):
    token: str
    telegram_id: Annotated[str, Field(pattern=r"^[0-9]{1,20}$")]


def content_payload(row):
    return {**dict(row), "audiences": json.loads(row["audiences"])}


def issue(conn, account_id, family=None):
    family = family or secrets.token_hex(16)
    access = secrets.token_urlsafe(32)
    refresh = secrets.token_urlsafe(48)
    now = int(time.time())
    conn.executemany("INSERT INTO session VALUES (?,?,?,?,?)", [
        (digest(access), account_id, "access", now + 900, family),
        (digest(refresh), account_id, "refresh", now + 2_592_000, family),
    ])
    return Tokens(access_token=access, refresh_token=refresh, account_id=account_id)


def account(authorization: Annotated[str | None, Header()] = None):
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(401, "Authentication required")
    with database() as conn:
        row = conn.execute(
            """SELECT a.*, s.family FROM account a JOIN session s ON s.account_id = a.id
               WHERE s.token_hash = ? AND s.kind = 'access' AND s.expires > ?""",
            (digest(authorization[7:]), int(time.time())),
        ).fetchone()
    if row is None:
        raise HTTPException(401, "Invalid or expired session")
    return dict(row)


Current = Annotated[dict, Depends(account)]


def require(user, *roles):
    if user["role"] not in roles:
        raise HTTPException(403, "Insufficient permission")


@app.get(API + "/health")
def health():
    return {"status": "ok"}


@app.post(API + "/auth/register", response_model=Tokens, status_code=201)
def register(data: Registration):
    try:
        with database(True) as conn:
            account_id = secrets.token_hex(16)
            conn.execute("INSERT INTO account VALUES (?,?,?,?,?,?)", (
                account_id, data.username.lower(), password_hash(data.password), "learner", data.audience, data.consent,
            ))
            return issue(conn, account_id)
    except sqlite3.IntegrityError as exc:
        raise HTTPException(409, "Username unavailable") from exc


@app.post(API + "/auth/login", response_model=Tokens)
def login(data: Credentials):
    with database() as conn:
        row = conn.execute("SELECT * FROM account WHERE username = ?", (data.username.lower(),)).fetchone()
    salt = row["password"].split("$")[0] if row else "00" * 16
    candidate = password_hash(data.password, salt)
    if row is None or not hmac.compare_digest(candidate, row["password"]):
        raise HTTPException(401, "Invalid credentials")
    with database(True) as conn:
        if not conn.execute("SELECT 1 FROM account WHERE id = ?", (row["id"],)).fetchone():
            raise HTTPException(401, "Invalid credentials")
        return issue(conn, row["id"])


@app.post(API + "/auth/refresh", response_model=Tokens)
def refresh(data: Refresh):
    with database(True) as conn:
        row = conn.execute(
            "SELECT * FROM session WHERE token_hash = ? AND kind = 'refresh' AND expires > ?",
            (digest(data.refresh_token), int(time.time())),
        ).fetchone()
        if row is None:
            raise HTTPException(401, "Invalid or expired refresh token")
        conn.execute("DELETE FROM session WHERE family = ?", (row["family"],))
        return issue(conn, row["account_id"], row["family"])


@app.post(API + "/auth/logout", status_code=204)
def logout(user: Current):
    with database(True) as conn:
        conn.execute("DELETE FROM session WHERE family = ?", (user["family"],))


@app.get(API + "/account", response_model=Profile)
def profile(user: Current):
    return user


@app.patch(API + "/account", response_model=Profile)
def preferences(data: Preferences, user: Current):
    with database(True) as conn:
        conn.execute("UPDATE account SET audience = ?, consent = ? WHERE id = ?", (data.audience, data.consent, user["id"]))
        if data.consent is None:
            conn.execute("DELETE FROM learning WHERE account_id = ?", (user["id"],))
            conn.execute("DELETE FROM processed_event WHERE account_id = ?", (user["id"],))
            conn.execute("DELETE FROM telegram_link WHERE account_id = ?", (user["id"],))
            conn.execute("DELETE FROM link_token WHERE account_id = ?", (user["id"],))
    return {**user, **data.model_dump()}


@app.delete(API + "/account", status_code=204)
def delete_account(user: Current):
    with database(True) as conn:
        conn.execute("DELETE FROM account WHERE id = ?", (user["id"],))


@app.get(API + "/content", response_model=ContentPage)
def content(
    kind: Kind | None = None,
    parent_id: str | None = None,
    q: Annotated[str, Query(max_length=100)] = "",
    offset: Annotated[int, Query(ge=0)] = 0,
    limit: Annotated[int, Query(ge=1, le=100)] = 50,
):
    with database() as conn:
        rows = conn.execute(PUBLIC + """
            AND (? IS NULL OR kind = ?) AND (? IS NULL OR parent_id = ?)
            AND (instr(title, ?) > 0 OR instr(lower(title_en), lower(?)) > 0 OR ? = '')
            ORDER BY id LIMIT ? OFFSET ?
        """, (kind, kind, parent_id, parent_id, q, q, q, limit + 1, offset)).fetchall()
    return ContentPage(items=[content_payload(row) for row in rows[:limit]], next_offset=offset + limit if len(rows) > limit else None)


@app.get(API + "/content/{item}", response_model=Content)
def content_item(item: str):
    with database() as conn:
        row = conn.execute(PUBLIC + " AND id = ?", (item,)).fetchone()
    if row is None:
        raise HTTPException(404, "Published content not found")
    return content_payload(row)


def audit(conn, item, version, actor, state):
    conn.execute(
        "INSERT INTO content_audit (id, version, actor, state) VALUES (?,?,?,?)",
        (item, version, actor, state),
    )


@app.get(API + "/editorial", response_model=list[EditorialRevision])
def revisions(user: Current):
    require(user, "admin", "editor", "reviewer")
    with database() as conn:
        return [content_payload(row) for row in conn.execute("SELECT * FROM revision ORDER BY id, version DESC")]


@app.post(API + "/editorial", response_model=EditorialRevision, status_code=201)
def draft(data: EditorialInput, user: Current):
    require(user, "admin", "editor")
    options = [line for line in data.body.splitlines() if line.strip()][1:]
    if data.kind in {"quiz", "assessment"}:
        if len(options) < 2 or data.correct_option is None or data.correct_option >= len(options):
            raise HTTPException(422, "Assessment must have at least two options and a correct option")
        if data.body_en and len([line for line in data.body_en.splitlines() if line.strip()]) != len(options) + 1:
            raise HTTPException(422, "English assessment options must match the Persian option order")
    elif data.correct_option is not None:
        raise HTTPException(422, "Only assessments and quizzes have answer keys")
    with database(True) as conn:
        previous = conn.execute(
            "SELECT version, kind, parent_id FROM revision WHERE id = ? ORDER BY version DESC LIMIT 1", (data.id,)
        ).fetchone()
        if previous and (previous["kind"] != data.kind or previous["parent_id"] != data.parent_id):
            raise HTTPException(409, "Content identity cannot change")
        if data.parent_id and (data.id == data.parent_id or not conn.execute(
            "SELECT 1 FROM revision WHERE id = ?", (data.parent_id,)
        ).fetchone()):
            raise HTTPException(422, "Invalid content parent")
        version = previous["version"] + 1 if previous else 1
        conn.execute(
            """INSERT INTO revision (id, version, kind, parent_id, title, title_en, body, author, state, correct_option, body_en, audiences)
               VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""",
            (data.id, version, data.kind, data.parent_id, data.title, data.title_en, data.body,
             user["id"], "draft", data.correct_option, data.body_en, json.dumps(data.audiences)),
        )
        audit(conn, data.id, version, user["id"], "draft")
    return EditorialRevision(**data.model_dump(), version=version, state="draft")


@app.post(API + "/editorial/{item}/{version}/{action}", response_model=EditorialRevision)
def transition(item: str, version: int, action: Literal["submit", "approve", "publish"], user: Current):
    previous, state, roles = {
        "submit": ("draft", "submitted", ("editor", "admin")),
        "approve": ("submitted", "approved", ("reviewer",)),
        "publish": ("approved", "published", ("admin",)),
    }[action]
    require(user, *roles)
    with database(True) as conn:
        row = conn.execute("SELECT * FROM revision WHERE id = ? AND version = ?", (item, version)).fetchone()
        if row is None:
            raise HTTPException(404, "Revision not found")
        if row["state"] != previous:
            raise HTTPException(409, "Invalid review transition")
        if action == "approve" and row["author"] == user["id"]:
            raise HTTPException(403, "Independent medical reviewer required")
        if action == "publish" and row["parent_id"] and not conn.execute(
            PUBLIC + " AND id = ?", (row["parent_id"],)
        ).fetchone():
            raise HTTPException(409, "Publish the parent first")
        reviewer = user["id"] if action == "approve" else row["reviewer"]
        if action == "publish" and reviewer is None:
            raise HTTPException(409, "Current medical approval required")
        conn.execute("UPDATE revision SET state = ?, reviewer = ? WHERE id = ? AND version = ?", (state, reviewer, item, version))
        audit(conn, item, version, user["id"], state)
    return {**content_payload(row), "state": state}


def award_certificate(conn, account_id, assessment):
    module = assessment["parent_id"]
    parent = conn.execute(PUBLIC + " AND id = ? AND kind = 'module'", (module,)).fetchone()
    if parent is None:
        return
    required = conn.execute(PUBLIC + " AND parent_id = ? AND kind = 'assessment'", (module,)).fetchall()
    results = {row["value"] for row in conn.execute(
        "SELECT value FROM learning WHERE kind='attempt' AND account_id=?", (account_id,)
    )}
    if required and all(f"{item['id']}:{item['version']}:pass" in results for item in required):
        conn.execute(
            "INSERT INTO learning VALUES (?, 'certificate', ?, ?, 1) ON CONFLICT DO NOTHING",
            (account_id, module, secrets.token_hex(16)),
        )


def sync(conn, account_id, events):
    account = conn.execute("SELECT consent FROM account WHERE id = ?", (account_id,)).fetchone()
    if account is None:
        raise HTTPException(401, "Account no longer exists")
    if account["consent"] is None:
        raise HTTPException(403, "Learning sync consent required")
    accepted, conflicts = [], []
    for event in events:
        seen = conn.execute("SELECT 1 FROM processed_event WHERE account_id = ? AND id = ?", (account_id, event.id)).fetchone()
        if seen:
            accepted.append(event.id)
            continue
        row = conn.execute(
            "SELECT value, version FROM learning WHERE account_id = ? AND kind = ? AND item = ?",
            (account_id, event.kind, event.item),
        ).fetchone()
        version = row["version"] if row else 0
        value = event.value
        if event.kind in {"bookmark", "progress"}:
            target = conn.execute(PUBLIC + " AND id = ?", (event.item,)).fetchone()
            expected = {"progress": {"complete"}, "bookmark": {"true", "false"}}[event.kind]
            if target is None or value not in expected:
                conflicts.append(event.id)
                continue
        assessment = None
        if event.kind == "attempt":
            fields = value.split(":")
            if len(fields) != 3:
                conflicts.append(event.id)
                continue
            assessment_id, submitted_version, answer = fields
            assessment = conn.execute(
                """SELECT * FROM revision WHERE id = ? AND version = ?
                   AND state = 'published' AND kind IN ('quiz','assessment')""",
                (assessment_id, submitted_version),
            ).fetchone()
            if not answer.isascii() or not answer.isdecimal() or len(answer) > 2 or not assessment:
                conflicts.append(event.id)
                continue
            options = [line for line in assessment["body"].splitlines() if line.strip()][1:]
            if int(answer) >= len(options) or assessment["correct_option"] is None or row is not None:
                conflicts.append(event.id)
                continue
            passed = int(answer) == assessment["correct_option"]
            value = f"{assessment_id}:{assessment['version']}:{'pass' if passed else 'fail'}"
        if event.kind != "progress" and version != event.base_version:
            conflicts.append(event.id)
            continue
        conn.execute(
            """INSERT INTO learning VALUES (?,?,?,?,?)
               ON CONFLICT(account_id,kind,item) DO UPDATE SET value=excluded.value, version=excluded.version""",
            (account_id, event.kind, event.item, value, version + 1),
        )
        conn.execute("INSERT INTO processed_event VALUES (?,?)", (account_id, event.id))
        accepted.append(event.id)
        if assessment and passed and assessment["kind"] == "assessment":
            award_certificate(conn, account_id, assessment)
    records = conn.execute("SELECT kind, item, value, version FROM learning WHERE account_id = ?", (account_id,)).fetchall()
    return SyncResult(records=[dict(row) for row in records], accepted=accepted, conflicts=conflicts)


@app.post(API + "/learning/sync", response_model=SyncResult)
def learning(request: SyncRequest, user: Current):
    with database(True) as conn:
        return sync(conn, user["id"], request.events)


@app.post(API + "/telegram/link-token", response_model=LinkCode)
def create_link(user: Current):
    if user["consent"] is None:
        raise HTTPException(403, "Learning sync consent required")
    token = secrets.token_urlsafe(24)
    now = int(time.time())
    with database(True) as conn:
        if not conn.execute("SELECT consent FROM account WHERE id = ?", (user["id"],)).fetchone()["consent"]:
            raise HTTPException(403, "Learning sync consent required")
        conn.execute("DELETE FROM link_token WHERE account_id = ? OR expires <= ?", (user["id"], now))
        conn.execute("INSERT INTO link_token VALUES (?,?,?)", (digest(token), user["id"], now + 300))
    return LinkCode(token=token, expires_in=300)


def telegram_service(x_bot_key: Annotated[str | None, Header()] = None):
    key = os.getenv("MINDMETR_BOT_API_KEY", "")
    if not key or not x_bot_key or not hmac.compare_digest(key.encode(), x_bot_key.encode()):
        raise HTTPException(403, "Forbidden")


@app.post(API + "/telegram/link", status_code=204, dependencies=[Depends(telegram_service)])
def redeem_link(request: LinkRequest):
    try:
        with database(True) as conn:
            row = conn.execute(
                "DELETE FROM link_token WHERE hash = ? AND expires > ? RETURNING account_id",
                (digest(request.token), int(time.time())),
            ).fetchone()
            if row is None:
                raise HTTPException(400, "Invalid or expired token")
            conn.execute("INSERT INTO telegram_link VALUES (?,?)", (request.telegram_id, row["account_id"]))
    except sqlite3.IntegrityError as exc:
        raise HTTPException(409, "Account already linked") from exc


def linked_account(conn, telegram_id):
    row = conn.execute(
        """SELECT a.id, a.audience FROM telegram_link t
           JOIN account a ON a.id=t.account_id WHERE t.telegram_id=? AND a.consent IS NOT NULL""",
        (telegram_id,),
    ).fetchone()
    if row is None:
        raise HTTPException(404, "Telegram account not linked")
    return row


@app.post(API + "/telegram/{telegram_id}/sync", response_model=SyncResult, dependencies=[Depends(telegram_service)])
def telegram_sync(telegram_id: str, request: SyncRequest):
    with database(True) as conn:
        return sync(conn, linked_account(conn, telegram_id)["id"], request.events)


@app.get(API + "/telegram/{telegram_id}/preferences", response_model=TelegramPreferences, dependencies=[Depends(telegram_service)])
def linked_preferences(telegram_id: str):
    with database() as conn:
        return dict(linked_account(conn, telegram_id))


@app.patch(API + "/telegram/{telegram_id}/preferences", response_model=TelegramPreferences, dependencies=[Depends(telegram_service)])
def update_linked_preferences(telegram_id: str, data: TelegramPreferences):
    with database(True) as conn:
        user = linked_account(conn, telegram_id)
        conn.execute("UPDATE account SET audience = ? WHERE id = ?", (data.audience, user["id"]))
        return data


@app.delete(API + "/telegram/link", status_code=204)
def unlink(user: Current):
    with database(True) as conn:
        conn.execute("DELETE FROM telegram_link WHERE account_id = ?", (user["id"],))
        conn.execute("DELETE FROM link_token WHERE account_id = ?", (user["id"],))


@app.get("/admin", include_in_schema=False)
def admin():
    return FileResponse(Path(__file__).resolve().parents[1] / "apps/admin/index.html", headers={
        "Cache-Control": "no-store",
        "Content-Security-Policy": "default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; frame-ancestors 'none'",
    })


@app.get("/admin/{asset}", include_in_schema=False)
def admin_asset(asset: Literal["panel.js", "panel.css"]):
    return FileResponse(Path(__file__).resolve().parents[1] / "apps/admin" / asset)
