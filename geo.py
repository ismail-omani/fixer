"""Best-effort city lookup for session metadata.

No geolocation key or dependency is required. Private/local addresses never leave
this process. Public lookups are cached and failures degrade to "Не определён".
"""
import ipaddress
import json
import time
import urllib.parse
import urllib.request

_cache = {}
_UNKNOWN = "Не определён"


def city_for_ip(ip):
    value = (ip or "").split(",")[0].strip()
    if not value:
        return _UNKNOWN
    try:
        address = ipaddress.ip_address(value)
    except ValueError:
        return _UNKNOWN
    if address.is_private or address.is_loopback or address.is_link_local:
        return "Локальная сеть"

    cached = _cache.get(value)
    now = time.time()
    if cached and now - cached[0] < 24 * 3600:
        return cached[1]

    city = _UNKNOWN
    url = "https://ip-api.com/json/" + urllib.parse.quote(value) + "?fields=status,city"
    try:
        req = urllib.request.Request(url, headers={"User-Agent": "Fixer/1.0"})
        with urllib.request.urlopen(req, timeout=2.5) as response:
            data = json.loads(response.read().decode("utf-8"))
        if data.get("status") == "success" and data.get("city"):
            city = str(data["city"])[:100]
    except Exception:
        # A failed lookup is cached too, so every login does not wait on a timeout.
        pass
    _cache[value] = (now, city)
    return city
