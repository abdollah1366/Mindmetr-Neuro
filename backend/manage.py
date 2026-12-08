import argparse

from backend.main import database, migrate

parser = argparse.ArgumentParser(description="Provision an existing learner account for editorial work")
parser.add_argument("username")
parser.add_argument("role", choices=["editor", "reviewer", "admin"])
args = parser.parse_args()
migrate()
with database(True) as conn:
    changed = conn.execute("UPDATE account SET role = ? WHERE username = ?", (args.role, args.username.lower()))
    if changed.rowcount != 1:
        parser.exit(1, "Account not found. Register the account first.\n")
    conn.execute("DELETE FROM session WHERE account_id = (SELECT id FROM account WHERE username = ?)", (args.username.lower(),))
