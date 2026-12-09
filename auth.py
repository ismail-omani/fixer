import hashlib
import os
import re
import secrets
import time
from datetime import datetime, timedelta, timezone

from werkzeug.security import check_password_hash, generate_password_hash

import db
import geo
import users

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


def create_session(user_id, ip_address="", user_agent="", device_name=""):
    sid = secrets.token_urlsafe(48)
    csrf = secrets.token_urlsafe(32)
    device = device_name.strip()[:120] or describe_device(user_agent)
    city = geo.city_for_ip(ip_address)
    created = _iso(_now())
    conn = db.get_db()
    conn.execute(
        "INSERT INTO sessions (token, csrf, user_id, created_at, expires_at, ip_address, "
        "user_agent, device_name, city, last_seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
        (sid, csrf, user_id, created, _iso(_now() + timedelta(days=SESSION_TTL_DAYS)),
         (ip_address or "")[:100], (user_agent or "")[:400], device, city, created),
    )
    conn.commit()
    conn.close()
    users.add_notification(user_id, "notify.session_new", ip=(ip_address or "Неизвестно"), device=device, city=city)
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
    if not row:
        conn.close()
        return None
    if row["expires_at"] < _iso(_now()):
        conn.close()
        return None
    conn.execute(
        "UPDATE sessions SET last_seen_at = ? WHERE token = ? "
        "AND (last_seen_at IS NULL OR last_seen_at < ?)",
        (_iso(_now()), sid, _iso(_now() - timedelta(minutes=5))),
    )
    conn.commit()
    conn.close()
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


def create_api_token(user_id, device_name="Linux", ip_address="", user_agent=""):
    token = secrets.token_urlsafe(48)
    name = (device_name or "Linux").strip()[:80] or "Linux"
    city = geo.city_for_ip(ip_address)
    conn = db.get_db()
    conn.execute(
        "INSERT INTO api_tokens (token_hash, user_id, device_name, created_at, last_used_at, "
        "ip_address, user_agent, city) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
        (_api_token_hash(token), user_id, name, _iso(_now()), _iso(_now()),
         (ip_address or "")[:100], (user_agent or "")[:400], city),
    )
    conn.commit()
    conn.close()
    users.add_notification(user_id, "notify.session_new", ip=(ip_address or "Неизвестно"), device=name, city=city)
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


# ---------- session metadata and listing ----------

def describe_device(user_agent):
    ua = (user_agent or "").lower()
    if "fixer/" in ua:
        return "Fixer Desktop · Linux"
    if "android" in ua:
        system = "Android"
    elif "windows" in ua:
        system = "Windows"
    elif "iphone" in ua or "ipad" in ua:
        system = "iOS"
    elif "mac os" in ua or "macintosh" in ua:
        system = "macOS"
    elif "linux" in ua:
        system = "Linux"
    else:
        system = "Неизвестная ОС"
    if "firefox" in ua:
        browser = "Firefox"
    elif "edg" in ua:
        browser = "Edge"
    elif "chrome" in ua or "chromium" in ua:
        browser = "Chrome"
    elif "safari" in ua:
        browser = "Safari"
    else:
        browser = "Браузер"
    return f"{browser} · {system}"


def format_duration(seconds, lang="ru"):
    seconds = max(0, int(seconds or 0))
    if seconds < 60:
        return "меньше минуты" if lang == "ru" else "less than a minute"
    minutes = seconds // 60
    if minutes < 60:
        return f"{minutes} мин" if lang == "ru" else f"{minutes} min"
    hours = minutes // 60
    if hours < 48:
        return f"{hours} ч" if lang == "ru" else f"{hours} h"
    days = hours // 24
    return f"{days} дн" if lang == "ru" else f"{days} d"


def list_sessions(user_id, current_sid="", current_api_token_id=None):
    """Return active browser and native-client sessions without exposing tokens."""
    now_dt = _now()
    now = _iso(now_dt)
    result = []
    conn = db.get_db()
    web_rows = conn.execute(
        "SELECT * FROM sessions WHERE user_id = ? AND expires_at > ? ORDER BY created_at DESC",
        (user_id, now),
    ).fetchall()
    api_rows = conn.execute(
        "SELECT * FROM api_tokens WHERE user_id = ? AND revoked_at IS NULL ORDER BY created_at DESC",
        (user_id,),
    ).fetchall()
    conn.close()

    for row in web_rows:
        created = row["created_at"]
        seconds = max(0, int((now_dt - datetime.fromisoformat(created)).total_seconds()))
        result.append({
            "id": "web-" + hashlib.sha256(row["token"].encode("utf-8")).hexdigest()[:16],
            "kind": "web",
            "device": row["device_name"] or describe_device(row["user_agent"]),
            "ip": row["ip_address"] or "Неизвестно",
            "city": row["city"] or "Не определён",
            "created_at": created,
            "last_active_at": row["last_seen_at"] or created,
            "duration_seconds": seconds,
            "duration_text": format_duration(seconds),
            "current": bool(current_sid) and row["token"] == current_sid,
        })
    for row in api_rows:
        created = row["created_at"]
        seconds = max(0, int((now_dt - datetime.fromisoformat(created)).total_seconds()))
        result.append({
            "id": f"api-{row['id']}",
            "kind": "desktop",
            "device": row["device_name"] or "Fixer Desktop",
            "ip": row["ip_address"] or "Неизвестно",
            "city": row["city"] or "Не определён",
            "created_at": created,
            "last_active_at": row["last_used_at"] or created,
            "duration_seconds": seconds,
            "duration_text": format_duration(seconds),
            "current": current_api_token_id == row["id"],
        })
    result.sort(key=lambda item: (not item["current"], item["created_at"]), reverse=False)
    # Newest first among non-current sessions; current is always first.
    current = [item for item in result if item["current"]]
    others = sorted((item for item in result if not item["current"]), key=lambda item: item["created_at"], reverse=True)
    return current + others
