import hashlib
import os
import re
import secrets
import time
from datetime import datetime, timedelta, timezone

from werkzeug.security import check_password_hash, generate_password_hash

import db

USERNAME_RE = re.compile(r"^[A-Za-z0-9_]{1,32}$")
SESSION_TTL_DAYS = 30
MAX_PASSWORD_LEN = 128
LOGIN_RATE_LIMIT = 5
LOGIN_RATE_WINDOW = 60


def _now():
    return datetime.now(timezone.utc)


def _iso(dt):
    return dt.isoformat(timespec="seconds")


def validate_username(username):
    if not USERNAME_RE.match(username):
        return "errors.username_invalid"
    if "admin" in username.lower():
        return "errors.username_admin"
    return None


def register(username, password):
    username = username.strip()
    err = validate_username(username)
    if err:
        return False, err
    if len(password) < 6 or len(password) > MAX_PASSWORD_LEN:
        return False, "errors.password_short"
    conn = db.get_db()
    existing = conn.execute("SELECT id FROM users WHERE username = ? COLLATE NOCASE", (username,)).fetchone()
    if existing:
        conn.close()
        return False, "errors.username_taken"
    phash = generate_password_hash(password)
    cur = conn.execute(
        "INSERT INTO users (username, password_hash, created_at) VALUES (?, ?, ?)",
        (username, phash, db.now_iso()),
    )
    conn.commit()
    uid = cur.lastrowid
    conn.close()
    return True, uid


def authenticate(username, password):
    row = db.get_user(username)
    if not row or not check_password_hash(row["password_hash"], password):
        return None
    return row


def create_session(user_id):
    sid = secrets.token_urlsafe(48)
    csrf = secrets.token_urlsafe(32)
    conn = db.get_db()
    conn.execute(
        "INSERT INTO sessions (token, csrf, user_id, created_at, expires_at) VALUES (?, ?, ?, ?, ?)",
        (sid, csrf, user_id, _iso(_now()), _iso(_now() + timedelta(days=SESSION_TTL_DAYS))),
    )
    conn.commit()
    conn.close()
    return sid, csrf


def load_session(sid):
    if not sid:
        return None
    conn = db.get_db()
    row = conn.execute(
        "SELECT s.csrf AS csrf, s.expires_at AS expires_at, u.id AS uid, u.username AS username "
        "FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token = ?",
        (sid,),
    ).fetchone()
    conn.close()
    if not row:
        return None
    if row["expires_at"] < _iso(_now()):
        return None
    return {"id": row["uid"], "username": row["username"], "csrf": row["csrf"]}


def delete_session(sid):
    if not sid:
        return
    conn = db.get_db()
    conn.execute("DELETE FROM sessions WHERE token = ?", (sid,))
    conn.commit()
    conn.close()


def purge_expired_sessions():
    conn = db.get_db()
    conn.execute("DELETE FROM sessions WHERE expires_at < ?", (_iso(_now()),))
    conn.commit()
    conn.close()


def set_cookie(resp, sid):
    resp.set_cookie(
        "sid",
        sid,
        max_age=SESSION_TTL_DAYS * 24 * 3600,
        httponly=True,
        samesite="Lax",
    )
    return resp


def clear_cookie(resp):
    resp.delete_cookie("sid")
    return resp


# ---------- API bearer tokens ----------

def _api_token_hash(token):
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def create_api_token(user_id, device_name="Linux"):
    token = secrets.token_urlsafe(48)
    name = (device_name or "Linux").strip()[:80] or "Linux"
    conn = db.get_db()
    conn.execute(
        "INSERT INTO api_tokens (token_hash, user_id, device_name, created_at, last_used_at) "
        "VALUES (?, ?, ?, ?, ?)",
        (_api_token_hash(token), user_id, name, _iso(_now()), _iso(_now())),
    )
    conn.commit()
    conn.close()
    return token


def load_api_token(token):
    if not token:
        return None
    conn = db.get_db()
    row = conn.execute(
        "SELECT t.id AS token_id, u.id AS uid, u.username AS username "
        "FROM api_tokens t JOIN users u ON u.id = t.user_id "
        "WHERE t.token_hash = ? AND t.revoked_at IS NULL",
        (_api_token_hash(token),),
    ).fetchone()
    if not row:
        conn.close()
        return None
    # Пишем last_used_at не чаще раза в пять минут: чат опрашивается часто.
    conn.execute(
        "UPDATE api_tokens SET last_used_at = ? WHERE id = ? "
        "AND (last_used_at IS NULL OR last_used_at < ?)",
        (_iso(_now()), row["token_id"], _iso(_now() - timedelta(minutes=5))),
    )
    conn.commit()
    conn.close()
    return {"id": row["uid"], "username": row["username"], "token_id": row["token_id"]}


def revoke_api_token(token):
    if not token:
        return
    conn = db.get_db()
    conn.execute(
        "UPDATE api_tokens SET revoked_at = ? WHERE token_hash = ? AND revoked_at IS NULL",
        (_iso(_now()), _api_token_hash(token)),
    )
    conn.commit()
    conn.close()


# ---------- shared login rate limit ----------

def login_rate_ok(ip):
    now = time.time()
    conn = db.get_db()
    conn.execute("DELETE FROM login_attempts WHERE attempted_at < ?", (now - LOGIN_RATE_WINDOW,))
    row = conn.execute(
        "SELECT COUNT(*) AS count FROM login_attempts WHERE ip = ? AND attempted_at >= ?",
        (ip, now - LOGIN_RATE_WINDOW),
    ).fetchone()
    conn.commit()
    conn.close()
    return row["count"] < LOGIN_RATE_LIMIT


def record_login_failure(ip):
    conn = db.get_db()
    conn.execute("INSERT INTO login_attempts (ip, attempted_at) VALUES (?, ?)", (ip, time.time()))
    conn.commit()
    conn.close()


def clear_login_failures(ip):
    conn = db.get_db()
    conn.execute("DELETE FROM login_attempts WHERE ip = ?", (ip,))
    conn.commit()
    conn.close()
