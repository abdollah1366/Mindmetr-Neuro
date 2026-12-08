CREATE TABLE account (
    id TEXT PRIMARY KEY, username TEXT UNIQUE NOT NULL, password TEXT NOT NULL,
    role TEXT NOT NULL CHECK(role IN ('learner','editor','reviewer','admin')),
    audience TEXT NOT NULL, consent TEXT
);
CREATE TABLE session (
    token_hash TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES account ON DELETE CASCADE,
    kind TEXT NOT NULL, expires INTEGER NOT NULL, family TEXT NOT NULL
);
CREATE INDEX session_family ON session(family);
CREATE TABLE revision (
    id TEXT NOT NULL, version INTEGER NOT NULL, kind TEXT NOT NULL,
    parent_id TEXT, title TEXT NOT NULL, title_en TEXT NOT NULL, body TEXT NOT NULL,
    author TEXT REFERENCES account ON DELETE SET NULL, reviewer TEXT REFERENCES account ON DELETE SET NULL,
    state TEXT NOT NULL CHECK(state IN ('draft','submitted','approved','published')),
    PRIMARY KEY(id, version)
);
CREATE TABLE content_audit (
    serial INTEGER PRIMARY KEY, id TEXT NOT NULL, version INTEGER NOT NULL,
    actor TEXT REFERENCES account ON DELETE SET NULL, state TEXT NOT NULL,
    occurred_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE TABLE learning (
    account_id TEXT NOT NULL REFERENCES account ON DELETE CASCADE,
    kind TEXT NOT NULL, item TEXT NOT NULL, value TEXT NOT NULL, version INTEGER NOT NULL,
    PRIMARY KEY(account_id, kind, item)
);
CREATE TABLE processed_event (
    account_id TEXT NOT NULL REFERENCES account ON DELETE CASCADE,
    id TEXT NOT NULL, PRIMARY KEY(account_id,id)
);
CREATE TABLE link_token (
    hash TEXT PRIMARY KEY, account_id TEXT NOT NULL REFERENCES account ON DELETE CASCADE,
    expires INTEGER NOT NULL
);
CREATE TABLE telegram_link (
    telegram_id TEXT PRIMARY KEY, account_id TEXT UNIQUE NOT NULL REFERENCES account ON DELETE CASCADE
);
