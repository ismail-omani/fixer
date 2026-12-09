"""JSON API v1 for native clients.

Bearer authentication is intentionally separate from browser cookie sessions.
The routes reuse the same business logic as the server-rendered website.
"""
import os
from functools import wraps

from flask import Blueprint, g, jsonify, request, send_from_directory

import auth
import chat
import db
import i18n
import tasks
import users


bp = Blueprint("api", __name__, url_prefix="/api/v1")


@bp.after_request
def api_no_store(resp):
    resp.headers["Cache-Control"] = "no-store"
    return resp


# ---------- responses and validation ----------

def _lang():
    return "en" if request.headers.get("Accept-Language", "ru").lower().startswith("en") else "ru"


def _error(key, status=400, message=None):
    code = key.removeprefix("errors.")
    if not message and key == "errors.file_too_big":
        message = i18n.translate(_lang(), key, size=25)
    text = message or i18n.translate(_lang(), key)
    return jsonify({"error": {"code": code, "message": text}}), status


def _json():
    data = request.get_json(silent=True)
    return data if isinstance(data, dict) else {}


def _bearer_token():
    value = request.headers.get("Authorization", "")
    scheme, _, token = value.partition(" ")
    return token.strip() if scheme.lower() == "bearer" else ""


def _public_user(row):
    return {"id": row["id"], "username": row["username"]}


def require_auth(fn):
    @wraps(fn)
    def wrapper(*args, **kwargs):
        token = _bearer_token()
        row = auth.load_api_token(token)
        if not row:
            return _error("errors.invalid_credentials", 401, "Authentication required" if _lang() == "en" else "Требуется вход в аккаунт")
        g.api_user = {"id": row["id"], "username": row["username"], "token_id": row["token_id"]}
        g.api_token = token
        return fn(*args, **kwargs)
    return wrapper


def _task_error(err):
    if not err:
        return None
    status = {
        "errors.task_not_found": 404,
        "errors.not_author": 403,
        "errors.not_allowed": 403,
        "errors.refused": 403,
        "errors.booked": 409,
        "errors.file_too_big": 413,
        "errors.avatar_size": 413,
    }.get(err, 400)
    return _error(err, status)


# ---------- health and authentication ----------

@bp.get("/health")
def health():
    return jsonify({"ok": True, "api": "v1"})


@bp.post("/auth/login")
def api_login():
    ip = request.remote_addr
    if not auth.login_rate_ok(ip):
        return _error("errors.too_many_attempts", 429)
    data = _json()
    username = str(data.get("username", "")).strip()
    password = str(data.get("password", ""))
    row = auth.authenticate(username, password)
    if not row:
        auth.record_login_failure(ip)
        return _error("errors.invalid_credentials", 401)
    auth.clear_login_failures(ip)
    device = request.headers.get("X-Device-Name", "Linux")
    token = auth.create_api_token(row["id"], device, request.remote_addr, request.headers.get("User-Agent", ""))
    return jsonify({"token": token, "user": _public_user(row)})


@bp.post("/auth/register")
def api_register():
    data = _json()
    username = str(data.get("username", "")).strip()
    password = str(data.get("password", ""))
    password2 = str(data.get("password2", ""))
    raw_contacts = data.get("contacts", [])
    contacts = []
    if isinstance(raw_contacts, list):
        for item in raw_contacts:
            if isinstance(item, dict):
                service = str(item.get("service", "")).strip()
                contact = str(item.get("contact", "")).strip()
                if service and contact:
                    contacts.append({"service": service, "contact": contact})
    if not contacts:
        return _error("errors.contacts_required")
    if password != password2:
        return _error("errors.password_mismatch")
    ok, result = auth.register(username, password)
    if not ok:
        return _error(result, 409 if result == "errors.username_taken" else 400)
    users.write_contacts(username, contacts)
    device = request.headers.get("X-Device-Name", "Linux")
    token = auth.create_api_token(result, device, request.remote_addr, request.headers.get("User-Agent", ""))
    row = db.get_user(username)
    return jsonify({"token": token, "user": _public_user(row)}), 201


@bp.post("/auth/logout")
@require_auth
def api_logout():
    auth.revoke_api_token(g.api_token)
    return jsonify({"ok": True})


@bp.get("/auth/me")
@require_auth
def api_me():
    return jsonify({"user": g.api_user})


# ---------- tasks ----------

def _task_summary(meta):
    return {
        "id": meta["id"],
        "title": meta["title"],
        "author": meta["author"],
        "created_at": meta["created_at"],
        "status": meta["status"],
        "booked_by": meta.get("booked_by"),
        "files": meta.get("files", []),
    }


def _task_detail(meta):
    username = g.api_user["username"]
    data = _task_summary(meta)
    data.update({
        "body": meta.get("body", ""),
        "refusals": meta.get("refusals", []),
        "completion_requested_by": (meta.get("completion") or {}).get("requested_by"),
        "completed_at": meta.get("completed_at"),
        "is_author": tasks.is_author(meta, username),
        "is_executor": tasks.is_executor(meta, username),
        "is_refused": tasks.is_refused(meta, username),
        "can_respond": (
            meta["status"] == "active"
            and meta["author"] != username
            and not tasks.is_refused(meta, username)
        ),
    })
    return data


@bp.get("/tasks")
@require_auth
def api_tasks():
    mode = request.args.get("mode", "active")
    if mode not in ("active", "completed"):
        mode = "active"
    statuses = {"active", "booked"} if mode == "active" else {"completed"}
    q = request.args.get("q", "").strip()
    rows = tasks.list_tasks(statuses, q)
    return jsonify({"tasks": [_task_summary(t) for t in rows], "mode": mode, "q": q})


@bp.get("/tasks/<task_id>")
@require_auth
def api_task(task_id):
    meta = tasks.load_task(task_id)
    if not meta:
        return _error("errors.task_not_found", 404)
    return jsonify({"task": _task_detail(meta)})


@bp.post("/tasks")
@require_auth
def api_task_create():
    data = _json()
    title = request.form.get("title", str(data.get("title", ""))).strip()
    text = request.form.get("text", str(data.get("text", "")))
    uploads = request.files.getlist("files")
    task_id, err = tasks.create_task(g.api_user["username"], title, text, uploads)
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))}), 201


@bp.route("/tasks/<task_id>", methods=["PUT", "PATCH", "POST"])
@require_auth
def api_task_update(task_id):
    data = _json()
    existing = tasks.load_task(task_id) if request.method == "PATCH" else None
    if request.method == "PATCH" and not existing:
        return _error("errors.task_not_found", 404)
    default_title = existing["title"] if existing else ""
    default_text = existing["body"] if existing else ""
    title = request.form.get("title", str(data.get("title", default_title))).strip()
    text = request.form.get("text", str(data.get("text", default_text)))
    uploads = request.files.getlist("files")
    delete_files = request.form.getlist("delete_files")
    if not delete_files and isinstance(data.get("delete_files"), list):
        delete_files = [str(x) for x in data["delete_files"]]
    err = tasks.update_task(task_id, g.api_user["username"], title, text, uploads, delete_files)
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.delete("/tasks/<task_id>")
@require_auth
def api_task_delete(task_id):
    err = tasks.delete_task(task_id, g.api_user["username"])
    if err:
        return _task_error(err)
    return jsonify({"ok": True})


@bp.get("/tasks/<task_id>/files/<path:filename>")
@require_auth
def api_task_file(task_id, filename):
    meta = tasks.load_task(task_id)
    if not meta:
        return _error("errors.task_not_found", 404)
    safe = tasks._safe_filename(filename)
    if safe not in meta["files"]:
        return _error("errors.task_not_found", 404)
    return send_from_directory(os.path.join(tasks.task_dir(task_id), "files"), safe, as_attachment=True)


@bp.post("/tasks/<task_id>/respond")
@require_auth
def api_task_respond(task_id):
    err = tasks.respond(task_id, g.api_user["username"])
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.post("/tasks/<task_id>/refuse")
@require_auth
def api_task_refuse_self(task_id):
    reason = str(_json().get("reason", request.form.get("reason", ""))).strip()
    err = tasks.refuse_self(task_id, g.api_user["username"], reason)
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.post("/tasks/<task_id>/refuse-executor")
@require_auth
def api_task_refuse_executor(task_id):
    data = _json()
    meta = tasks.load_task(task_id)
    if not meta:
        return _error("errors.task_not_found", 404)
    username = str(data.get("username", request.form.get("username", meta.get("booked_by") or ""))).strip()
    reason = str(data.get("reason", request.form.get("reason", ""))).strip()
    err = tasks.refuse_executor(task_id, g.api_user["username"], username, reason)
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.post("/tasks/<task_id>/complete-request")
@require_auth
def api_task_complete_request(task_id):
    err = tasks.request_completion(task_id, g.api_user["username"])
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.post("/tasks/<task_id>/complete-respond")
@require_auth
def api_task_complete_respond(task_id):
    action = str(_json().get("action", request.form.get("action", "")))
    err = tasks.respond_completion(task_id, g.api_user["username"], action)
    if err:
        return _task_error(err)
    return jsonify({"task": _task_detail(tasks.load_task(task_id))})


@bp.get("/top")
@require_auth
def api_top():
    return jsonify({"rows": tasks.top_executors(10)})


# ---------- users, avatars and contacts ----------

@bp.get("/users/search")
@require_auth
def api_user_search():
    q = request.args.get("q", "").strip()
    me = g.api_user["id"]
    out = []
    for row in users.search_users(q):
        if row["id"] == me:
            continue
        has = chat.has_conversation(me, row["id"])
        unread = 0
        if has:
            conv_id = chat.get_or_create(me, row["id"])
            unread = chat.unread_count(conv_id, me)
        out.append({"username": row["username"], "has_chat": has, "unread": unread})
    out.sort(key=lambda x: (not x["has_chat"], x["username"].lower()))
    return jsonify({"users": out})


@bp.get("/users/<username>")
@require_auth
def api_user_profile(username):
    row = db.get_user(username)
    if not row:
        return _error("chat.not_found", 404)
    canonical = row["username"]
    tab = request.args.get("tab", "inprogress")
    if tab not in ("inprogress", "completed", "posted"):
        tab = "inprogress"
    if tab == "inprogress":
        user_tasks = tasks.user_tasks(canonical, "executor", {"booked"})
    elif tab == "completed":
        user_tasks = tasks.user_tasks(canonical, "executor", {"completed"})
    else:
        user_tasks = tasks.user_tasks(canonical, "author", {"active", "booked", "completed"})
    is_self = g.api_user["username"].lower() == canonical.lower()
    return jsonify({
        "user": _public_user(row),
        "is_self": is_self,
        "contacts": users.read_contacts(canonical),
        "avatar_url": f"/api/v1/users/{canonical}/avatar",
        "tasks": [_task_summary(t) for t in user_tasks],
        "tab": tab,
    })


@bp.get("/users/<username>/avatar")
@require_auth
def api_user_avatar(username):
    from flask import Response
    row = db.get_user(username)
    canonical = row["username"] if row else username
    path = users.avatar_path(canonical)
    if path:
        return send_from_directory(users.user_folder(canonical), os.path.basename(path))
    return Response(users.default_avatar_svg(canonical), mimetype="image/svg+xml")


@bp.put("/users/me/contacts")
@require_auth
def api_contacts_replace():
    raw = _json().get("contacts")
    if not isinstance(raw, list):
        return _error("errors.invalid_input")
    contacts = []
    for item in raw:
        if not isinstance(item, dict):
            return _error("errors.contact_invalid")
        service = str(item.get("service", "")).strip()
        contact = str(item.get("contact", "")).strip()
        if not service or not contact or len(service) > 100 or len(contact) > 200:
            return _error("errors.contact_invalid")
        candidate = {"service": service, "contact": contact}
        if not any(users.contacts_equal(candidate, old) for old in contacts):
            contacts.append(candidate)
    users.write_contacts(g.api_user["username"], contacts)
    return jsonify({"contacts": contacts})


@bp.post("/users/me/avatar")
@require_auth
def api_avatar_upload():
    err = users.save_avatar(g.api_user["username"], request.files.get("avatar"))
    if err:
        return _task_error(err)
    return jsonify({"ok": True})


@bp.delete("/users/me/avatar")
@require_auth
def api_avatar_delete():
    users.delete_avatar(g.api_user["username"])
    return jsonify({"ok": True})


# ---------- sessions and notifications ----------

@bp.get("/sessions")
@require_auth
def api_sessions():
    rows = auth.list_sessions(
        g.api_user["id"],
        current_api_token_id=g.api_user["token_id"],
    )
    return jsonify({"sessions": rows})


@bp.get("/notifications")
@require_auth
def api_notifications():
    return jsonify({
        "notifications": users.notifications_for(g.api_user["id"]),
        "unread": users.unread_count(g.api_user["id"]),
        "chat_unread": chat.total_unread(g.api_user["id"]),
    })


@bp.post("/notifications/<int:notif_id>/read")
@require_auth
def api_notification_read(notif_id):
    users.mark_read(notif_id, g.api_user["id"])
    return jsonify({"ok": True})


@bp.post("/notifications/read-all")
@require_auth
def api_notifications_read_all():
    users.mark_all_read(g.api_user["id"])
    return jsonify({"ok": True})


@bp.delete("/notifications/<int:notif_id>")
@require_auth
def api_notification_delete(notif_id):
    users.delete_notification(notif_id, g.api_user["id"])
    return jsonify({"ok": True})


# ---------- chats ----------

def _conversation(username):
    other = db.get_user(username)
    if not other or other["id"] == g.api_user["id"]:
        return None, None
    conv_id = chat.get_or_create(g.api_user["id"], other["id"])
    conv = chat.conversation(conv_id)
    if not chat.is_participant(conv, g.api_user["id"]):
        return None, None
    return conv_id, other


def _message_out(m):
    return {
        "id": m["id"],
        "sender": m.get("sender_name", ""),
        "mine": m.get("mine", False),
        "body": m.get("body", ""),
        "attachment": m.get("attachment"),
        "created_at": m.get("created_at"),
        "time": (m.get("created_at") or "").replace("T", " ")[:16],
    }


@bp.get("/chats")
@require_auth
def api_chats():
    convs = chat.conversations_for(g.api_user["id"])
    out = []
    for c in convs:
        last = c.get("last")
        out.append({
            "id": c["id"],
            "other_name": c["other_name"],
            "unread": c["unread"],
            "last": _message_out(last) if last else None,
        })
    return jsonify({"chats": out, "total_unread": chat.total_unread(g.api_user["id"])})


@bp.get("/chats/<username>/messages")
@require_auth
def api_chat_messages(username):
    conv_id, other = _conversation(username)
    if not conv_id:
        return _error("chat.not_found", 404)
    after_raw = request.args.get("after")
    if after_raw is None:
        rows = chat.messages(conv_id)
    else:
        try:
            after = max(0, int(after_raw))
        except (TypeError, ValueError):
            after = 0
        rows = chat.new_messages(conv_id, after)
    for m in rows:
        m["mine"] = m["sender_id"] == g.api_user["id"]
    return jsonify({
        "conversation_id": conv_id,
        "other_user": _public_user(other),
        "messages": [_message_out(m) for m in rows],
    })


@bp.post("/chats/<username>/messages")
@require_auth
def api_chat_send(username):
    conv_id, other = _conversation(username)
    if not conv_id:
        return _error("chat.not_found", 404)
    data = _json()
    body = request.form.get("body", str(data.get("body", "")))
    msg_id, err = chat.send(conv_id, g.api_user["id"], body, request.files.get("attachment"))
    if err:
        return _task_error(err)
    chat.mark_read(conv_id, g.api_user["id"])
    preview = (body or "📎")[:80]
    users.add_notification(other["id"], "notify.message", user=g.api_user["username"], body=preview)
    found = [m for m in chat.new_messages(conv_id, msg_id - 1) if m["id"] == msg_id]
    if not found:
        return _error("errors.invalid_input", 500)
    message = found[0]
    message["mine"] = True
    return jsonify({"message": _message_out(message)}), 201


@bp.post("/chats/<username>/read")
@require_auth
def api_chat_read(username):
    conv_id, other = _conversation(username)
    if not conv_id:
        return _error("chat.not_found", 404)
    chat.mark_read(conv_id, g.api_user["id"])
    users.mark_message_notifications_read(g.api_user["id"], other["username"])
    return jsonify({"ok": True})


@bp.get("/chats/<username>/attachments/<path:name>")
@require_auth
def api_chat_attachment(username, name):
    conv_id, _ = _conversation(username)
    if not conv_id:
        return _error("chat.not_found", 404)
    path = chat.attachment_path(conv_id, name)
    if not path:
        return _error("errors.task_not_found", 404)
    return send_from_directory(chat.conv_files_dir(conv_id), os.path.basename(path), as_attachment=True)


def register_error_handlers(app):
    @app.errorhandler(404)
    def api_not_found(err):
        if request.path.startswith("/api/"):
            return _error("errors.task_not_found", 404, "Not found" if _lang() == "en" else "Не найдено")
        return err

    @app.errorhandler(405)
    def api_method_not_allowed(err):
        if request.path.startswith("/api/"):
            return _error("errors.not_allowed", 405, "Method not allowed" if _lang() == "en" else "Метод не поддерживается")
        return err

    @app.errorhandler(413)
    def api_too_large(err):
        if request.path.startswith("/api/"):
            return _error("errors.file_too_big", 413, "File too large" if _lang() == "en" else "Файл слишком большой")
        return err
