#!/usr/bin/env python3
# Mock Xtream server for Salim TV 2.9 screenshots. Sample catalog only,
# no real account data. Streams redirect to public test content.
import json, struct, zlib, hashlib
from http.server import BaseHTTPRequestHandler, HTTPServer
from urllib.parse import urlparse, parse_qs

LIVE_CATS = [
    ("1", "قنوات رياضية"), ("2", "قنوات إخبارية"), ("3", "قنوات عامة"),
    ("4", "قنوات أطفال"), ("5", "قنوات دينية"),
    ("6", "قنوات منوعة"),
]
# Invented channel names only — no real providers, safe for ads.
LIVE = [
    ("101", "الرياضة 1 HD", "1"), ("102", "الرياضة 2 HD", "1"),
    ("103", "الملعب HD", "1"), ("104", "الكورة 1", "1"),
    ("105", "سبورت بلس", "1"),
    ("201", "أخبار 24", "2"), ("202", "الأخبار العربية", "2"),
    ("203", "نبض الأخبار", "2"), ("204", "الخبر الآن", "2"),
    ("301", "دراما 1", "3"), ("302", "دراما بلس", "3"),
    ("303", "سينما هوم", "3"), ("304", "عالم الترفيه", "3"),
    ("305", "قناة العائلة", "3"), ("306", "المحور اليوم", "3"), ("307", "ألوان", "3"),
    ("401", "أطفالنا", "4"), ("402", "كرتون لاند", "4"),
    ("403", "عالم الصغار", "4"),
    ("501", "نور القرآن", "5"), ("502", "هدى", "5"),
    ("601", "منوعات 1", "6"), ("602", "منوعات 2", "6"),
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

    def do_GET(self):
        u = urlparse(self.path)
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
                         "category_id": c, "container_extension": "mp4", "direct_source": ""}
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
                eps = [{"id": "e%d" % n, "title": t, "season": "1", "episode_num": str(n),
                        "container_extension": "mp4", "added": "1700000000",
                        "info": {"movie_image": "", "duration": "42:00"}}
                       for n, t in [(1, "الحلقة الأولى"), (2, "الحلقة الثانية"), (3, "الحلقة الثالثة")]]
                return self._json({"seasons": [{"season": 1, "name": "الموسم 1"}],
                                   "info": {"plot": "مسلسل تجريبي للعرض فقط."},
                                   "episodes": {"1": eps}})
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
            # Match the requested container: HLS for live, a real MP4 for VOD
            # (ExoPlayer picks its extractor from the requested extension).
            if u.path.endswith(".m3u8"):
                loc = "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"
            else:
                loc = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4"
            self.send_response(302)
            self.send_header("Location", loc)
            self.end_headers()
            return
        self.send_response(404)
        self.end_headers()

HTTPServer(("0.0.0.0", 8080), H).serve_forever()
