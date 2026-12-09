import tempfile
import unittest

import app as fixer_app
import chat
import db
import tasks
import users


class WebSmokeTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        db.DB_PATH = self.tmp.name + "/test.db"
        tasks.TASKS_DIR = self.tmp.name + "/tasks"
        users.U_DIR = self.tmp.name + "/u"
        chat.CHAT_FILES_DIR = self.tmp.name + "/chat_files"
        db.init_db()
        fixer_app.app.config.update(TESTING=True)
        self.client = fixer_app.app.test_client()

    def tearDown(self):
        self.tmp.cleanup()

    def test_register_task_and_logout_still_work(self):
        self.assertEqual(self.client.get("/register").status_code, 200)
        response = self.client.post("/register", data={
            "username": "webuser",
            "password": "secret1",
            "password2": "secret1",
            "service": "Telegram",
            "contact": "@webuser",
        })
        self.assertEqual(response.status_code, 302)
        self.assertEqual(self.client.get("/").status_code, 200)

        conn = db.get_db()
        session = conn.execute("SELECT csrf FROM sessions ORDER BY rowid DESC LIMIT 1").fetchone()
        conn.close()
        created = self.client.post("/tasks/new", data={
            "csrf": session["csrf"], "title": "Web task", "text": "Web still works",
        })
        self.assertEqual(created.status_code, 302)
        self.assertIn("/tasks/", created.headers["Location"])
        self.assertEqual(self.client.get(created.headers["Location"]).status_code, 200)
        settings = self.client.get("/settings")
        self.assertEqual(settings.status_code, 200)
        settings_text = settings.get_data(as_text=True)
        self.assertIn("Текущая сессия", settings_text)
        self.assertIn("127.0.0.1", settings_text)
        self.assertIn("Локальная сеть", settings_text)
        summary = self.client.get("/notifications/summary")
        self.assertEqual(summary.status_code, 200)
        self.assertEqual(summary.get_json()["unread"], 1)
        self.assertEqual(summary.get_json()["chat_unread"], 0)
        self.assertEqual(summary.headers["Cache-Control"], "no-store")
        feed = self.client.get("/notifications/feed")
        self.assertEqual(feed.status_code, 200)
        self.assertIn("Новая сессия аккаунта", feed.get_data(as_text=True))
        self.assertEqual(feed.headers["Cache-Control"], "no-store")
        logged_out = self.client.post("/logout", data={"csrf": session["csrf"]})
        self.assertEqual(logged_out.status_code, 302)
        self.assertEqual(self.client.get("/").status_code, 302)


if __name__ == "__main__":
    unittest.main()
