import json
from pathlib import Path

from backend.main import ContentInput, audit, database, migrate

if __name__ == "__main__":
    migrate()
    source = Path(__file__).with_name("content") / "ect-draft.json"
    with database(True) as conn:
        for record in json.loads(source.read_text()):
            item = ContentInput.model_validate(record)
            inserted = conn.execute(
                """INSERT INTO revision (id, version, kind, parent_id, title, title_en, body, state)
                   VALUES (?,1,?,?,?,?,?,'draft') ON CONFLICT(id,version) DO NOTHING""",
                (item.id, item.kind, item.parent_id, item.title, item.title_en, item.body),
            )
            if inserted.rowcount:
                audit(conn, item.id, 1, None, "draft")
