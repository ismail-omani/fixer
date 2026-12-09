import io
import tempfile
import threading
import unittest

import app as fixer_app
import auth
import chat
import db
import tasks
import users


class ApiV1Test(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        db.DB_PATH = self.tmp.name + "/test.db"
        tasks.TASKS_DIR = self.tmp.name + "/tasks"
        users.U_DIR = self.tmp.name + "/u"
        chat.CHAT_FILES_DIR = self.tmp.name + "/chat_files"
        db.init_db()
        auth.clear_login_failures("127.0.0.1")
        fixer_app.app.config.update(TESTING=True)
        self.client = fixer_app.app.test_client()

    def tearDown(self):
        self.tmp.cleanup()

    def register(self, username):
        response = self.client.post("/api/v1/auth/register", json={
            "username": username,
            "password": "secret1",
            "password2": "secret1",
            "contacts": [{"service": "Telegram", "contact": "@" + username}],
        })
        self.assertEqual(response.status_code, 201, response.get_data(as_text=True))
        return response.get_json()["token"]

    @staticmethod
    def headers(token):
        return {"Authorization": "Bearer " + token}

    def test_full_native_api_flow(self):
        self.assertEqual(self.client.get("/api/v1/health").status_code, 200)
        self.assertEqual(self.client.get("/api/v1/tasks").status_code, 401)

        alice = self.register("alice")
        bob = self.register("bob")
        self.assertNotEqual(alice, bob)

        # Raw bearer tokens are never persisted server-side.
        conn = db.get_db()
        stored = conn.execute("SELECT token_hash FROM api_tokens").fetchall()
        conn.close()
        hashes = [row["token_hash"] for row in stored]
        self.assertNotIn(alice, hashes)
        self.assertNotIn(bob, hashes)

        me = self.client.get("/api/v1/auth/me", headers=self.headers(alice))
        self.assertEqual(me.get_json()["user"]["username"], "alice")
        bad = self.client.post("/api/v1/auth/login", json={"username": "alice", "password": "wrong"})
        self.assertEqual(bad.status_code, 401)

        created = self.client.post("/api/v1/tasks", headers=self.headers(alice), json={
            "title": "Test task", "text": "Native API body",
        })
        self.assertEqual(created.status_code, 201, created.get_data(as_text=True))
        task_id = created.get_json()["task"]["id"]

        feed = self.client.get("/api/v1/tasks?mode=active&q=Native", headers=self.headers(bob))
        self.assertEqual(len(feed.get_json()["tasks"]), 1)

        response = self.client.post(f"/api/v1/tasks/{task_id}/respond", headers=self.headers(bob))
        self.assertEqual(response.status_code, 200)
        self.assertEqual(response.get_json()["task"]["booked_by"], "bob")
        duplicate = self.client.post(f"/api/v1/tasks/{task_id}/respond", headers=self.headers(bob))
        self.assertEqual(duplicate.status_code, 409)

        locked_edit = self.client.put(f"/api/v1/tasks/{task_id}", headers=self.headers(alice), json={"title": "Nope"})
        self.assertEqual(locked_edit.status_code, 403)

        completion = self.client.post(f"/api/v1/tasks/{task_id}/complete-request", headers=self.headers(bob))
        self.assertEqual(completion.get_json()["task"]["completion_requested_by"], "bob")
        accepted = self.client.post(f"/api/v1/tasks/{task_id}/complete-respond", headers=self.headers(alice), json={"action": "accept"})
        self.assertEqual(accepted.get_json()["task"]["status"], "completed")
        completed = self.client.get("/api/v1/tasks?mode=completed", headers=self.headers(alice))
        self.assertEqual(len(completed.get_json()["tasks"]), 1)
        top = self.client.get("/api/v1/top", headers=self.headers(alice)).get_json()["rows"]
        self.assertEqual(top[0]["username"], "bob")
        self.assertEqual(top[0]["done"], 1)

        uploaded = self.client.post("/api/v1/tasks", headers=self.headers(alice), data={
            "title": "File task", "text": "with file",
            "files": (io.BytesIO(b"hello api"), "hello.txt"),
        }, content_type="multipart/form-data")
        self.assertEqual(uploaded.status_code, 201, uploaded.get_data(as_text=True))
        file_task = uploaded.get_json()["task"]
        download = self.client.get(f"/api/v1/tasks/{file_task['id']}/files/hello.txt", headers=self.headers(alice))
        self.assertEqual(download.data, b"hello api")
        download.close()

        sent = self.client.post("/api/v1/chats/alice/messages", headers=self.headers(bob), data={
            "body": "hello from native",
        })
        self.assertEqual(sent.status_code, 201, sent.get_data(as_text=True))
        self.assertEqual(sent.get_json()["message"]["body"], "hello from native")
        notifications = self.client.get("/api/v1/notifications", headers=self.headers(alice)).get_json()
        self.assertEqual(notifications["chat_unread"], 1)
        messages = self.client.get("/api/v1/chats/bob/messages", headers=self.headers(alice))
        self.assertEqual(messages.status_code, 200)
        self.assertEqual(messages.get_json()["messages"][-1]["body"], "hello from native")
        self.assertEqual(self.client.post("/api/v1/chats/bob/read", headers=self.headers(alice)).status_code, 200)
        chats = self.client.get("/api/v1/chats", headers=self.headers(alice)).get_json()
        self.assertEqual(chats["total_unread"], 0)
        found = self.client.get("/api/v1/users/search?q=bob", headers=self.headers(alice)).get_json()["users"]
        self.assertTrue(found[0]["has_chat"])

        replaced = self.client.put("/api/v1/users/me/contacts", headers=self.headers(alice), json={
            "contacts": [{"service": "Email", "contact": "alice@example.test"}],
        })
        self.assertEqual(replaced.status_code, 200)
        profile = self.client.get("/api/v1/users/alice?tab=posted", headers=self.headers(alice))
        self.assertTrue(profile.get_json()["is_self"])
        self.assertEqual(profile.get_json()["contacts"][0]["service"], "Email")
        self.assertEqual(len(profile.get_json()["tasks"]), 2)

        avatar = self.client.post("/api/v1/users/me/avatar", headers=self.headers(alice), data={
            "avatar": (io.BytesIO(b"fake png content"), "avatar.png"),
        }, content_type="multipart/form-data")
        self.assertEqual(avatar.status_code, 200)
        avatar_response = self.client.get("/api/v1/users/alice/avatar", headers=self.headers(alice))
        self.assertEqual(avatar_response.status_code, 200)
        avatar_response.close()
        self.assertEqual(self.client.delete("/api/v1/users/me/avatar", headers=self.headers(alice)).status_code, 200)

        self.assertEqual(self.client.post("/api/v1/notifications/read-all", headers=self.headers(alice)).status_code, 200)
        self.assertEqual(self.client.get("/api/v1/notifications", headers=self.headers(alice)).get_json()["unread"], 0)
        self.assertEqual(self.client.post("/api/v1/auth/logout", headers=self.headers(alice)).status_code, 200)
        self.assertEqual(self.client.get("/api/v1/auth/me", headers=self.headers(alice)).status_code, 401)

    def test_refusals_and_chat_attachment(self):
        alice = self.register("alice2")
        bob = self.register("bob2")
        created = self.client.post("/api/v1/tasks", headers=self.headers(alice), json={"title": "Refusal flow"})
        task_id = created.get_json()["task"]["id"]
        self.client.post(f"/api/v1/tasks/{task_id}/respond", headers=self.headers(bob))
        refused = self.client.post(f"/api/v1/tasks/{task_id}/refuse", headers=self.headers(bob), json={"reason": "busy"})
        self.assertEqual(refused.get_json()["task"]["status"], "active")
        self.assertIsNone(refused.get_json()["task"]["booked_by"])
        again = self.client.post(f"/api/v1/tasks/{task_id}/respond", headers=self.headers(bob))
        self.assertEqual(again.status_code, 403)

        sent = self.client.post("/api/v1/chats/alice2/messages", headers=self.headers(bob), data={
            "body": "attachment",
            "attachment": (io.BytesIO(b"chat file data"), "note.txt"),
        }, content_type="multipart/form-data")
        self.assertEqual(sent.status_code, 201, sent.get_data(as_text=True))
        self.assertEqual(sent.get_json()["message"]["attachment"], "note.txt")
        download = self.client.get("/api/v1/chats/bob2/attachments/note.txt", headers=self.headers(alice))
        self.assertEqual(download.status_code, 200)
        self.assertEqual(download.data, b"chat file data")
        download.close()

        notes = self.client.get("/api/v1/notifications", headers=self.headers(alice)).get_json()["notifications"]
        self.assertTrue(notes)
        deleted = self.client.delete(f"/api/v1/notifications/{notes[0]['id']}", headers=self.headers(alice))
        self.assertEqual(deleted.status_code, 200)

    def test_patch_large_upload_and_case_canonicalization(self):
        alice = self.register("AliceCase")
        created = self.client.post("/api/v1/tasks", headers=self.headers(alice), json={
            "title": "Original title", "text": "Original body",
        })
        task_id = created.get_json()["task"]["id"]
        patched = self.client.patch(f"/api/v1/tasks/{task_id}", headers=self.headers(alice), json={"title": "New title"})
        self.assertEqual(patched.status_code, 200)
        self.assertEqual(patched.get_json()["task"]["body"], "Original body")
        patched = self.client.patch(f"/api/v1/tasks/{task_id}", headers=self.headers(alice), json={"text": "New body"})
        self.assertEqual(patched.get_json()["task"]["title"], "New title")

        too_big = io.BytesIO(b"x" * (26 * 1024 * 1024))
        rejected = self.client.post("/api/v1/tasks", headers=self.headers(alice), data={
            "title": "Must not exist", "files": (too_big, "huge.bin"),
        }, content_type="multipart/form-data")
        self.assertEqual(rejected.status_code, 413)
        self.assertEqual(rejected.get_json()["error"]["code"], "file_too_big")
        self.assertEqual(len(tasks.list_tasks({"active", "booked", "completed"})), 1)

        unchanged = self.client.patch(f"/api/v1/tasks/{task_id}", headers=self.headers(alice), data={
            "title": "Must not be saved", "files": (io.BytesIO(b"x" * (26 * 1024 * 1024)), "huge.bin"),
        }, content_type="multipart/form-data")
        self.assertEqual(unchanged.status_code, 413)
        current = tasks.load_task(task_id)
        self.assertEqual(current["title"], "New title")
        self.assertEqual(current["body"], "New body")

        profile = self.client.get("/api/v1/users/alicecase?tab=posted", headers=self.headers(alice))
        self.assertEqual(profile.status_code, 200)
        self.assertTrue(profile.get_json()["is_self"])
        self.assertEqual(profile.get_json()["user"]["username"], "AliceCase")
        self.assertEqual(len(profile.get_json()["tasks"]), 1)
        self.assertTrue(profile.get_json()["contacts"])
        self.assertIn("/users/AliceCase/avatar", profile.get_json()["avatar_url"])

    def test_only_one_executor_can_book_concurrently(self):
        self.register("author_race")
        self.register("executor_one")
        self.register("executor_two")
        task_id, error = tasks.create_task("author_race", "Race task", "one booking only", [])
        self.assertIsNone(error)
        barrier = threading.Barrier(3)
        results = []
        results_lock = threading.Lock()

        def respond(username):
            barrier.wait()
            result = tasks.respond(task_id, username)
            with results_lock:
                results.append(result)

        first = threading.Thread(target=respond, args=("executor_one",))
        second = threading.Thread(target=respond, args=("executor_two",))
        first.start()
        second.start()
        barrier.wait()
        first.join()
        second.join()
        self.assertEqual(results.count(None), 1, results)
        self.assertEqual(results.count("errors.booked"), 1, results)
        self.assertEqual(tasks.load_task(task_id)["status"], "booked")

    def test_login_rate_limit_uses_shared_database(self):
        self.register("limited_user")
        for _ in range(5):
            response = self.client.post("/api/v1/auth/login", json={"username": "limited_user", "password": "bad"})
            self.assertEqual(response.status_code, 401)
        blocked = self.client.post("/api/v1/auth/login", json={"username": "limited_user", "password": "secret1"})
        self.assertEqual(blocked.status_code, 429)

    def test_sessions_and_all_required_notifications(self):
        author = self.register("notify_author")
        executor = self.register("notify_executor")

        sessions = self.client.get("/api/v1/sessions", headers=self.headers(author))
        self.assertEqual(sessions.status_code, 200)
        first = sessions.get_json()["sessions"][0]
        self.assertTrue(first["current"])
        self.assertEqual(first["ip"], "127.0.0.1")
        self.assertEqual(first["city"], "Локальная сеть")
        self.assertGreaterEqual(first["duration_seconds"], 0)
        self.assertEqual(first["kind"], "desktop")
        self.assertNotIn(author, sessions.get_data(as_text=True))

        author_notes = self.client.get("/api/v1/notifications", headers=self.headers(author)).get_json()["notifications"]
        self.assertIn("notify.session_new", [n["key"] for n in author_notes])

        task_id = self.client.post("/api/v1/tasks", headers=self.headers(author), json={"title": "Notify task"}).get_json()["task"]["id"]
        self.client.post(f"/api/v1/tasks/{task_id}/respond", headers=self.headers(executor))
        author_keys = [n["key"] for n in self.client.get("/api/v1/notifications", headers=self.headers(author)).get_json()["notifications"]]
        self.assertIn("notify.respond", author_keys)
        self.client.post(f"/api/v1/tasks/{task_id}/refuse", headers=self.headers(executor), json={"reason": "busy"})
        author_keys = [n["key"] for n in self.client.get("/api/v1/notifications", headers=self.headers(author)).get_json()["notifications"]]
        self.assertIn("notify.refuse_executor", author_keys)

        second_task = self.client.post("/api/v1/tasks", headers=self.headers(author), json={"title": "Reject executor"}).get_json()["task"]["id"]
        self.client.post(f"/api/v1/tasks/{second_task}/respond", headers=self.headers(executor))
        self.client.post(f"/api/v1/tasks/{second_task}/refuse-executor", headers=self.headers(author), json={"reason": "other"})
        executor_keys = [n["key"] for n in self.client.get("/api/v1/notifications", headers=self.headers(executor)).get_json()["notifications"]]
        self.assertIn("notify.refuse_author", executor_keys)

        self.client.post("/api/v1/chats/notify_executor/messages", headers=self.headers(author), data={"body": "notification"})
        executor_keys = [n["key"] for n in self.client.get("/api/v1/notifications", headers=self.headers(executor)).get_json()["notifications"]]
        self.assertIn("notify.message", executor_keys)

        second_login = self.client.post("/api/v1/auth/login", json={"username": "notify_author", "password": "secret1"}, headers={"X-Device-Name": "Second Linux"})
        second_token = second_login.get_json()["token"]
        rows = self.client.get("/api/v1/sessions", headers=self.headers(second_token)).get_json()["sessions"]
        self.assertEqual(len(rows), 2)
        self.assertEqual(sum(1 for row in rows if row["current"]), 1)
        self.assertTrue(rows[0]["current"])
        self.assertEqual(rows[0]["device"], "Second Linux")


if __name__ == "__main__":
    unittest.main()
