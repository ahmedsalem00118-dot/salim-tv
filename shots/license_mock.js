// Test-only license server for emulator screenshots. Signs with shots/test_sign.pem (NOT the production key).
// Control: GET /__mode?m=trial3|trial20|expired|active
const http = require("http"), fs = require("fs"), crypto = require("crypto"), path = require("path");
const key = fs.readFileSync(path.join(__dirname, "test_sign.pem"));
let mode = "trial3";
let force = false;
const log = [];
const DAY = 86400000;
function answer(dev) {
  const now = Date.now();
  let state, exp;
  if (mode === "expired") { state = "expired"; exp = 0; }
  else if (mode === "active") { state = "active"; exp = now + 90 * DAY; }
  else { state = "trial"; exp = now + (mode === "trial20" ? 15 : 3) * DAY; }
  const payload = JSON.stringify({ device_id: dev, state, expires_at: exp, server_time: now, valid_until: now + 3 * DAY, ...(force ? { force_update: true } : {}) });
  const sig = crypto.sign("sha256", Buffer.from(payload), key).toString("base64");
  return { payload, sig };
}
http.createServer((req, res) => {
  const u = new URL(req.url, "http://x");
  if (u.pathname === "/__force") { force = u.searchParams.get("on") === "1"; res.end("force " + force); return; }
  if (u.pathname === "/__log") { res.end(log.join("\n")); return; }
  if (u.pathname === "/__mode") { mode = u.searchParams.get("m"); res.end("ok " + mode); return; }
  let body = "";
  req.on("data", (c) => (body += c));
  req.on("end", () => {
    let b = {}; try { b = JSON.parse(body); } catch (e) {}
    res.setHeader("content-type", "application/json");
    if (u.pathname === "/v1/status") { log.push("status app_version=" + b.app_version + " platform=" + b.platform); }
    if (u.pathname === "/v1/status") return res.end(JSON.stringify(answer(b.device_id)));
    if (u.pathname === "/v1/redeem") {
      if (String(b.code).toUpperCase() === "TEST-CODE-0001") { mode = "active"; return res.end(JSON.stringify(answer(b.device_id))); }
      res.statusCode = 400; return res.end(JSON.stringify({ error: "invalid_code" }));
    }
    res.statusCode = 404; res.end("{}");
  });
}).listen(8787, "0.0.0.0");
