#!/usr/bin/env python3
# Mock Xtream server for Salim TV 2.9 screenshots. Sample catalog only,
# no real account data. Streams redirect to public test content.
import json, struct, zlib, hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import urlparse, parse_qs

LIVE_CATS = [
    ("1", "قنوات رياضية"), ("2", "قنوات إخبارية"), ("3", "قنوات عامة"),
    ("4", "قنوات أطفال"), ("5", "قنوات دينية"),
    ("6", "beIN Sports Extra - القنوات الرياضية الإضافية"),
]
LIVE = [
    ("101", "beIN Sports 1 HD", "1"), ("102", "beIN Sports 2 HD", "1"),
    ("103", "SSC 1 HD", "1"), ("104", "الكأس 1 HD", "1"),
    ("105", "أبوظبي الرياضية 1", "1"),
    ("201", "الجزيرة الإخبارية", "2"), ("202", "العربية", "2"),
    ("203", "الحدث", "2"), ("204", "الشرقية نيوز", "2"),
    ("301", "MBC 1", "3"), ("302", "MBC دراما", "3"),
    ("303", "روتانا سينما", "3"), ("304", "روتانا خليجية", "3"),
    ("305", "الإمارات", "3"), ("306", "دبي", "3"), ("307", "SBC", "3"),
    ("401", "سبيستون", "4"), ("402", "كرتون نتورك بالعربية", "4"),
    ("403", "ماجد للأطفال", "4"),
    ("501", "القرآن الكريم", "5"), ("502", "السنة النبوية", "5"),
    ("601", "beIN Extra 1", "6"), ("602", "beIN Extra 2", "6"),
]
# Repro of Ahmed's crash: realistic big server (~16k movies / 8k series).
VOD_CATS = [(str(i + 1), ("أفلام عربية %d" % (i + 1)) if i % 3 else ("Movies EN %d" % (i + 1))) for i in range(40)]
VOD = [(str(10000 + i),
        ("فيلم عربي طويل الاسم رقم %d نسخة كاملة" % i) if i % 3 else ("Some Very Long English Movie Title %d Extended Cut" % i),
        str(i % 40 + 1), "7.%d" % (i % 9)) for i in range(16000)]
SER_CATS = [(str(i + 1), ("مسلسلات عربية %d" % (i + 1)) if i % 3 else ("Series EN %d" % (i + 1))) for i in range(25)]
SERIES = [(str(90000 + i),
           ("مسلسل عربي رقم %d" % i) if i % 3 else ("English Series Title %d" % i),
           str(i % 25 + 1), "8.%d" % (i % 9)) for i in range(8000)]

def png_bytes(seed, w, h):
    n = int(hashlib.md5(seed.encode()).hexdigest(), 16)
    r1, g1, b1 = 20 + n % 60, 25 + (n >> 7) % 50, 50 + (n >> 13) % 80
    r2, g2, b2 = (n >> 5) % 90, 15 + (n >> 11) % 60, 30 + (n >> 17) % 90
    raw = b""
    for y in range(h):
        raw += b"\x00"
        t = y / max(h - 1, 1)
        row = bytes(v for _ in range(w) for v in
                    (int(r1 + (r2 - r1) * t), int(g1 + (g2 - g1) * t), int(b1 + (b2 - b1) * t)))
        raw += row
    def chunk(tag, data):
        c = tag + data
        return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(raw, 6))
            + chunk(b"IEND", b""))

def cat_json(cats):
    return [{"category_id": c, "category_name": n, "parent_id": 0} for c, n in cats]

class H(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def _json(self, obj):
        b = json.dumps(obj, ensure_ascii=False).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(b)))
        self.end_headers()
        self.wfile.write(b)

    UPDATE_VERSION = ["2.24"]  # /__updatemode?v=X changes what /update.json serves

    def do_POST(self):
        u = urlparse(self.path)
        if u.path == "/ai/consult":
            n = int(self.headers.get("Content-Length", "0"))
            import json as _j
            try: q = _j.loads(self.rfile.read(n) or b"{}").get("text", "")
            except Exception: q = ""
            if "channel" in q or "sport" in q:
                return self._json({"kind": "channel", "query": "beIN", "reply": "دي قنوات رياضية من عندك، اختار وشغّل.", "max_minutes": None})
            if "series" in q:
                return self._json({"kind": "series", "query": "مسلسل عربي", "reply": "دي مسلسلات قريبة من طلبك.", "max_minutes": None})
            if "english" in q:
                # misspelled English keywords: "englsh movi" should still match "English Movie" titles
                return self._json({"kind": "movie", "query": "englsh movi", "reply": "English fuzzy results.", "max_minutes": None})
            if "typo" in q or "fuzzy" in q:
                # misspelled Arabic keywords: فلم (missing ي) + عربى (alef-maqsura) should match فيلم عربي
                return self._json({"kind": "movie", "query": "فلم عربى", "reply": "دي أفلام عربية بالبحث التقريبي.", "max_minutes": None})
            return self._json({"kind": "movie", "query": "فيلم عربي", "reply": "دي أفلام أكشن أقل من ساعتين من مكتبتك.", "max_minutes": 120})
        self.send_response(404); self.end_headers()

    def do_GET(self):
        u = urlparse(self.path)
        if u.path == "/__updatemode":
            q = parse_qs(u.query)
            H.UPDATE_VERSION[0] = q.get("v", ["2.24"])[0]
            self.send_response(200); self.end_headers(); self.wfile.write(b"ok")
            return
        if u.path == "/update.json":
            v = H.UPDATE_VERSION[0]
            return self._json({
                "tag_name": "test", "name": "Salim TV Test (%s test)" % v,
                "body": "version: %s" % v,
                "assets": [{"name": "SalimTV-test.apk", "size": 8388608,
                            "browser_download_url": "http://10.0.2.2:8080/__update.apk"}]})
        if u.path == "/__update.apk":
            # 8 MB throttled so the progress dialog is visible in CI shots
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Length", str(8 * 1024 * 1024))
            self.end_headers()
            import time
            chunk = b"SALIMTVFAKEAPK" * 8192  # ~112 KB
            sent = 0
            while sent < 8 * 1024 * 1024:
                try: self.wfile.write(chunk)
                except BrokenPipeError: break
                sent += len(chunk); time.sleep(0.05)
            return
        if u.path.endswith("player_api.php"):
            q = parse_qs(u.query)
            act = q.get("action", [""])[0]
            if not act:
                return self._json({
                    "user_info": {"username": q.get("username", ["demo"])[0], "password": "demo",
                                  "message": "", "auth": 1, "status": "Active",
                                  "exp_date": "1767225600", "is_trial": "0",
                                  "max_connections": "1", "created_at": "1700000000"},
                    "server_info": {"url": "10.0.2.2", "port": "8080", "https_port": "",
                                    "server_protocol": "http", "timezone": "Asia/Riyadh"}})
            cid = q.get("category_id", [""])[0]
            if act == "get_live_categories": return self._json(cat_json(LIVE_CATS))
            if act == "get_vod_categories": return self._json(cat_json(VOD_CATS))
            if act == "get_series_categories": return self._json(cat_json(SER_CATS))
            if act == "get_live_streams":
                rows = [{"num": i + 1, "name": n, "stream_type": "live", "stream_id": s,
                         "stream_icon": "http://10.0.2.2:8080/img/live/%s.png" % s,
                         "epg_channel_id": "", "added": "1700000000", "category_id": c,
                         "tv_archive": 0, "direct_source": "", "tv_archive_duration": 0}
                        for i, (s, n, c) in enumerate(LIVE) if not cid or c == cid]
                return self._json(rows)
            if act == "get_vod_streams":
                rows = [{"num": i + 1, "name": n, "stream_type": "movie", "stream_id": s,
                         "stream_icon": "http://10.0.2.2:8080/img/vod/%s.png" % s,
                         "rating": r, "rating_5based": float(r) / 2, "added": "1700000000",
                         "category_id": c, "container_extension": "mp4", "direct_source": "", "pad": "x" * 900, "custom_sid": "", "tmdb": "123456"}
                        for i, (s, n, c, r) in enumerate(VOD) if not cid or c == cid]
                return self._json(rows)
            if act == "get_series":
                rows = [{"num": i + 1, "name": n, "series_id": s,
                         "cover": "http://10.0.2.2:8080/img/series/%s.png" % s,
                         "plot": "", "cast": "", "director": "", "genre": "",
                         "releaseDate": "2024", "last_modified": "1700000000",
                         "rating": r, "rating_5based": float(r) / 2, "category_id": c}
                        for i, (s, n, c, r) in enumerate(SERIES) if not cid or c == cid]
                return self._json(rows)
            if act == "get_vod_info":
                return self._json({"info": {"plot": "", "releasedate": "2024",
                                            "genre": "", "duration": "01:55:00"},
                                   "movie_data": {"stream_id": 1, "name": "",
                                                  "container_extension": "mp4"}})
            if act == "get_series_info":
                return self._json({"seasons": [], "info": {"plot": "plot"}, "episodes": {"1": [{"id":"9001","episode_num":1,"title":"البداية","container_extension":"mp4","season":1,"info":{}},{"id":"9002","episode_num":2,"title":"الصفقة","container_extension":"mp4","season":1,"info":{}},{"id":"9003","episode_num":3,"title":"ليلة طويلة جدا في المدينة القديمة","container_extension":"mp4","season":1,"info":{}},{"id":"9004","episode_num":4,"title":"","container_extension":"mp4","season":1,"info":{}},{"id":"9005","episode_num":5,"title":"سر القصر","container_extension":"mp4","season":1,"info":{}},{"id":"9006","episode_num":6,"title":"العودة","container_extension":"mp4","season":1,"info":{}},{"id":"9007","episode_num":7,"title":"الحقيقة","container_extension":"mp4","season":1,"info":{}},{"id":"9008","episode_num":8,"title":"النهاية","container_extension":"mp4","season":1,"info":{}}]}})
            return self._json({})
        if u.path.startswith("/img/"):
            parts = u.path.strip("/").split("/")
            kind, fn = parts[1], parts[2]
            w, h = (240, 240) if kind == "live" else (300, 450)
            b = png_bytes(kind + fn, w, h)
            self.send_response(200)
            self.send_header("Content-Type", "image/png")
            self.send_header("Content-Length", str(len(b)))
            self.end_headers()
            return self.wfile.write(b)
        if u.path.startswith(("/live/", "/movie/", "/series/")):
            self.send_response(302)
            self.send_header("Location", "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4" if u.path.startswith(("/movie/", "/series/")) else "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8")
            self.end_headers()
            return
        self.send_response(404)
        self.end_headers()

HTTPServer(("0.0.0.0", 8080), H).serve_forever()
