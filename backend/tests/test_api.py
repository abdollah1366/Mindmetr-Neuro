import os
import tempfile
import unittest
from unittest.mock import patch

from fastapi.testclient import TestClient

from backend.main import app, database, digest


class ApiTest(unittest.TestCase):
    def setUp(self):
        directory = self.enterContext(tempfile.TemporaryDirectory())
        self.enterContext(patch.dict(os.environ, {
            "MINDMETR_DB": f"{directory}/test.sqlite3",
            "MINDMETR_BOT_API_KEY": "test-key",
        }))
        self.api = self.enterContext(TestClient(app))

    def register(self, username, role="learner"):
        creds = {"username": username, "password": "test-password-123"}
        response = self.api.post("/api/v1/auth/register", json={
            **creds, "audience": "family", "consent": "2026-01",
        })
        self.assertEqual(response.status_code, 201, response.text)
        tokens = response.json()
        with database(True) as conn:
            conn.execute("UPDATE account SET role = ? WHERE id = ?", (role, tokens["account_id"]))
        return tokens, {"Authorization": f"Bearer {tokens['access_token']}"}

    def publish(self, item="first", kind="lesson", body="Reviewed education", parent_id=None, correct_option=None):
        _, editor = self.register(f"editor-{item}", "editor")
        _, reviewer = self.register(f"reviewer-{item}", "reviewer")
        _, admin = self.register(f"admin-{item}", "admin")
        result = self.api.post("/api/v1/editorial", headers=editor, json={
            "id": item, "kind": kind, "title": "Title", "body": body,
            "parent_id": parent_id, "correct_option": correct_option,
        })
        self.assertEqual(result.status_code, 201, result.text)
        root = f"/api/v1/editorial/{item}/1"
        self.assertEqual(self.api.get(f"/api/v1/content/{item}").status_code, 404)
        self.assertEqual(self.api.post(root + "/publish", headers=admin).status_code, 409)
        self.assertEqual(self.api.post(root + "/submit", headers=editor).status_code, 200)
        self.assertEqual(self.api.post(root + "/approve", headers=editor).status_code, 403)
        self.assertEqual(self.api.post(root + "/approve", headers=reviewer).status_code, 200)
        self.assertEqual(self.api.get(f"/api/v1/content/{item}").status_code, 404)
        self.assertEqual(self.api.post(root + "/publish", headers=admin).status_code, 200)
        self.assertEqual(self.api.get(f"/api/v1/content/{item}").json()["version"], 1)

    def test_auth_rotation_and_delete(self):
        tokens, auth = self.register("learner")
        fresh = self.api.post("/api/v1/auth/refresh", json={"refresh_token": tokens["refresh_token"]})
        self.assertEqual(fresh.status_code, 200)
        self.assertEqual(self.api.get("/api/v1/account", headers=auth).status_code, 401)
        self.assertEqual(self.api.post("/api/v1/auth/refresh", json={"refresh_token": tokens["refresh_token"]}).status_code, 401)
        fresh_auth = {"Authorization": f"Bearer {fresh.json()['access_token']}"}
        self.assertEqual(self.api.delete("/api/v1/account", headers=fresh_auth).status_code, 204)
        self.assertEqual(self.api.get("/api/v1/account", headers=fresh_auth).status_code, 401)

    def test_validation_does_not_echo_password(self):
        response = self.api.post("/api/v1/auth/login", json={"username": "abc", "password": "secret"})
        self.assertEqual(response.status_code, 422)
        self.assertNotIn("secret", response.text)

    def test_content_publication_and_pagination(self):
        self.publish()
        self.publish("second")
        page = self.api.get("/api/v1/content", params={"limit": 1}).json()
        self.assertEqual([row["id"] for row in page["items"]], ["first"])
        self.assertEqual(page["next_offset"], 1)
        self.assertIsNone(self.api.get("/api/v1/content", params={"offset": 1}).json()["next_offset"])

    def test_offline_sync_is_idempotent_and_server_wins_conflict(self):
        self.publish()
        _, auth = self.register("learner")
        event = {"id": "mutation", "item": "first", "kind": "bookmark", "value": "true", "base_version": 0}
        url = "/api/v1/learning/sync"
        first = self.api.post(url, headers=auth, json={"events": [event]}).json()
        self.assertEqual(first["accepted"], ["mutation"])
        self.assertEqual(self.api.post(url, headers=auth, json={"events": [event]}).json(), first)
        stale = {**event, "id": "stale", "value": "false"}
        change = self.api.post(url, headers=auth, json={"events": [stale]}).json()
        self.assertEqual(change["conflicts"], ["stale"])
        self.assertEqual(change["records"][0]["value"], "true")

    def test_telegram_link_is_single_use_expires_and_syncs(self):
        self.publish()
        _, auth = self.register("learner")
        bot = {"X-Bot-Key": "test-key"}
        token = self.api.post("/api/v1/telegram/link-token", headers=auth).json()["token"]
        link = {"telegram_id": "123", "token": token}
        url = "/api/v1/telegram/link"
        self.assertEqual(self.api.post(url, json=link).status_code, 403)
        self.assertEqual(self.api.post(url, headers=bot, json=link).status_code, 204)
        self.assertEqual(self.api.post(url, headers=bot, json=link).status_code, 400)
        preferences = "/api/v1/telegram/123/preferences"
        self.assertEqual(self.api.get(preferences, headers=bot).json(), {"audience": "family"})
        self.assertEqual(self.api.patch(preferences, headers=bot, json={"audience": "nursing"}).status_code, 200)
        self.assertEqual(self.api.get("/api/v1/account", headers=auth).json()["audience"], "nursing")
        event = {"id": "telegram", "kind": "progress", "item": "first", "value": "complete"}
        self.assertEqual(self.api.post("/api/v1/telegram/123/sync", headers=bot, json={"events": [event]}).status_code, 200)
        self.assertEqual(self.api.post("/api/v1/learning/sync", headers=auth, json={"events": []}).json()["records"][0]["value"], "complete")
        expired = self.api.post("/api/v1/telegram/link-token", headers=auth).json()["token"]
        with database(True) as conn:
            conn.execute("UPDATE link_token SET expires=0 WHERE hash=?", (digest(expired),))
        self.assertEqual(self.api.post(url, headers=bot, json={**link, "token": expired}).status_code, 400)
        self.assertEqual(self.api.patch("/api/v1/account", headers=auth, json={"audience": "family", "consent": None}).status_code, 200)
        self.assertEqual(self.api.post("/api/v1/telegram/123/sync", headers=bot, json={"events": []}).status_code, 404)
        self.assertEqual(self.api.post("/api/v1/learning/sync", headers=auth, json={"events": []}).status_code, 403)

    def test_certificate_requires_server_graded_published_assessment(self):
        self.publish("module", "module")
        self.publish("final", "assessment", "Question\nCorrect\nIncorrect", "module", 0)
        self.assertNotIn("correct_option", self.api.get("/api/v1/content/final").json())
        _, auth = self.register("learner")
        url = "/api/v1/learning/sync"
        wrong = {"id": "wrong", "item": "wrong", "kind": "attempt", "value": "final:1:1"}
        correct = {"id": "correct", "item": "correct", "kind": "attempt", "value": "final:1:0"}
        forged = {"id": "forged", "item": "forged", "kind": "attempt", "value": "final:1:pass"}
        response = self.api.post(url, headers=auth, json={"events": [wrong, forged]}).json()
        self.assertEqual(response["conflicts"], ["forged"])
        self.assertEqual([row["value"] for row in response["records"]], ["final:1:fail"])
        response = self.api.post(url, headers=auth, json={"events": [correct]}).json()
        certificates = [row for row in response["records"] if row["kind"] == "certificate"]
        self.assertEqual(len(certificates), 1)
        self.assertEqual(certificates[0]["item"], "module")
        self.assertEqual(self.api.post(url, headers=auth, json={"events": [correct]}).json(), response)

    def test_android_routes_match_openapi(self):
        from pathlib import Path
        import re

        spec = self.api.get("/api/v1/openapi.json").json()["paths"]
        path = Path(os.getenv("MINDMETR_ANDROID_CONTRACT", "apps/android/core/network/src/main/java/ir/mindmetr/neuro/network/NeuroApi.kt"))
        source = path.read_text()
        routes = re.findall(r'@(GET|POST|DELETE|PATCH)\("([^"]+)"\)', source)
        self.assertGreater(len(routes), 10)
        for method, route in routes:
            self.assertIn(method.lower(), spec[f"/api/v1/{route}"])
