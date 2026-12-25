#!/usr/bin/env python3
"""
HID Keyboard & Trackpad — Real-Time Web Mouse Pointer Simulator
===============================================================
1. Listens on TCP 127.0.0.1:7654 (same protocol as server.py — zero host cursor hijacking)
2. Serves a live Virtual Desktop + Mouse Pointer Simulator on http://127.0.0.1:8765
3. Streams every HID packet over Server-Sent Events (SSE) with microsecond timestamps
   so you can test trackpad sensitivity, clicks, drag, scroll, gestures, and millisecond pacing live.

Run:
    python HIDKeyboard/web_simulator.py
"""

import json
import os
import queue
import socket
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

TCP_PORT = 7654
HTTP_PORT = 8765
LOG_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), "bt_telemetry_logs")
os.makedirs(LOG_DIR, exist_ok=True)

clients_lock = threading.Lock()
sse_clients = []
connected_phone = {"addr": None, "connected_at": None}


def broadcast(event_obj):
    payload = f"data: {json.dumps(event_obj)}\n\n".encode("utf-8")
    with clients_lock:
        dead = []
        for q in sse_clients:
            try:
                q.put_nowait(payload)
            except queue.Full:
                dead.append(q)
        for q in dead:
            sse_clients.remove(q)


def handle_tcp_client(conn, addr):
    try:
        conn.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
    except OSError:
        pass
    connected_phone["addr"] = f"{addr[0]}:{addr[1]}"
    connected_phone["connected_at"] = time.time()
    print(f"[SIM-TCP] Connected: {addr[0]}:{addr[1]}", flush=True)
    broadcast({"type": "status", "connected": True, "addr": connected_phone["addr"], "ts": time.perf_counter() * 1000.0})

    buf = b""
    last_move_ms = None
    try:
        while True:
            data = conn.recv(4096)
            if not data:
                break
            buf += data
            if len(buf) > 1_048_576:
                break
            while b"\x00" in buf:
                msg, buf = buf.split(b"\x00", 1)
                text = msg.decode("utf-8", errors="replace")
                now_ms = time.perf_counter() * 1000.0
                if text == "__PING__":
                    conn.sendall(b"PONG\x00")
                    broadcast({"type": "ping", "ts": now_ms})
                    continue
                if text == "__START__" or text == "__STOP__":
                    broadcast({"type": "stream", "cmd": text, "ts": now_ms})
                    continue
                if text.startswith("__MOUSE_MOVE__:"):
                    parts = text.split(":")
                    if len(parts) == 3:
                        dx, dy = int(parts[1]), int(parts[2])
                        dt_ms = (now_ms - last_move_ms) if last_move_ms is not None else 0.0
                        if dt_ms > 500.0:
                            dt_ms = 0.0
                        last_move_ms = now_ms
                        broadcast({"type": "move", "dx": dx, "dy": dy, "dt": round(dt_ms, 2), "ts": now_ms})
                    continue
                if text.startswith("__MOUSE_BTN__:"):
                    parts = text.split(":")
                    if len(parts) == 3:
                        broadcast({"type": "btn", "btn": parts[1], "down": parts[2] == "1", "ts": now_ms})
                    continue
                if text.startswith("__MOUSE_CLICK__:"):
                    btn = text.split(":", 1)[1]
                    broadcast({"type": "click", "btn": btn, "ts": now_ms})
                    continue
                if text.startswith("__MOUSE_SCROLL__:"):
                    parts = text.split(":")
                    if len(parts) == 3:
                        broadcast({"type": "scroll", "wh": int(parts[1]), "wv": int(parts[2]), "ts": now_ms})
                    continue
                if text.startswith("__COMBO__:"):
                    broadcast({"type": "combo", "name": text.split(":", 1)[1], "ts": now_ms})
                    continue
                if text.startswith("__CHAR_MOD__:"):
                    parts = text.split(":", 2)
                    if len(parts) == 3:
                        broadcast({"type": "char_mod", "mod": int(parts[1]), "ch": parts[2], "ts": now_ms})
                    continue
                broadcast({"type": "text", "text": text, "ts": now_ms})
    except (ConnectionResetError, BrokenPipeError, OSError):
        pass
    finally:
        conn.close()
        connected_phone["addr"] = None
        print(f"[SIM-TCP] Disconnected: {addr[0]}:{addr[1]}", flush=True)
        broadcast({"type": "status", "connected": False, "addr": None, "ts": time.perf_counter() * 1000.0})


def get_local_ip():
    try:
        s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        s.connect(("8.8.8.8", 80))
        ip = s.getsockname()[0]
        s.close()
        return ip
    except Exception:
        return "127.0.0.1"


LAN_IP = get_local_ip()


def tcp_server_loop():
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", TCP_PORT))
    srv.listen(4)
    print(f"[SIM-TCP] Listening on 0.0.0.0:{TCP_PORT} (Wi-Fi LAN IP: {LAN_IP}:{TCP_PORT})", flush=True)
    while True:
        conn, addr = srv.accept()
        threading.Thread(target=handle_tcp_client, args=(conn, addr), daemon=True).start()


HTML_PAGE = r"""<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="UTF-8">
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<title>HID Keyboard — Live Mouse Pointer & Millisecond Bench</title>
<style>
  :root {
    --bg: #0f1115;
    --surface: #171a21;
    --raised: #1e222b;
    --border: #2a303c;
    --text: #eef1f6;
    --muted: #8b95a7;
    --amber: #f59e0b;
    --amber-dim: rgba(245, 158, 11, 0.16);
    --green: #22c55e;
    --red: #ef4444;
    --blue: #38bdf8;
  }
  * { box-sizing: border-box; margin: 0; padding: 0; }
  body {
    font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif;
    background: var(--bg);
    color: var(--text);
    height: 100vh;
    display: flex;
    flex-direction: column;
    overflow: hidden;
  }
  header {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 10px 18px;
    background: var(--surface);
    border-bottom: 1px solid var(--border);
    gap: 12px;
  }
  .brand { display: flex; align-items: center; gap: 10px; font-weight: 600; font-size: 14px; }
  .dot { width: 9px; height: 9px; border-radius: 50%; background: var(--amber); box-shadow: 0 0 8px var(--amber); }
  .dot.ok { background: var(--green); box-shadow: 0 0 8px var(--green); }
  .metrics {
    display: flex;
    gap: 10px;
    flex-wrap: wrap;
    font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
    font-size: 12px;
  }
  .pill {
    background: var(--raised);
    border: 1px solid var(--border);
    border-radius: 6px;
    padding: 4px 10px;
    display: flex;
    align-items: center;
    gap: 6px;
  }
  .pill span.lbl { color: var(--muted); font-size: 11px; }
  .pill span.val { color: var(--text); font-weight: 600; }
  .pill span.val.accent { color: var(--amber); }
  .btn {
    background: var(--raised);
    color: var(--text);
    border: 1px solid var(--border);
    border-radius: 6px;
    padding: 5px 10px;
    font-size: 12px;
    cursor: pointer;
  }
  .btn:hover { border-color: var(--amber); }

  main {
    flex: 1;
    display: grid;
    grid-template-columns: 1fr 310px;
    min-height: 0;
  }

  /* Virtual Desktop Stage */
  #stage {
    position: relative;
    background:
      radial-gradient(circle at 1px 1px, #232834 1px, transparent 0) 0 0 / 24px 24px,
      var(--bg);
    overflow: hidden;
    user-select: none;
  }
  .corner-target {
    position: absolute;
    width: 78px;
    height: 44px;
    border: 1px dashed var(--border);
    border-radius: 8px;
    display: flex;
    align-items: center;
    justify-content: center;
    font-family: monospace;
    font-size: 11px;
    color: var(--muted);
    background: rgba(23, 26, 33, 0.7);
    transition: border-color 0.12s, background 0.12s, color 0.12s;
  }
  .corner-target.hit {
    border-color: var(--green);
    background: rgba(34, 197, 94, 0.18);
    color: var(--green);
  }
  #ct-tl { top: 14px; left: 14px; }
  #ct-tr { top: 14px; right: 14px; }
  #ct-bl { bottom: 14px; left: 14px; }
  #ct-br { bottom: 14px; right: 14px; }

  /* Sniper precision micro-targets */
  .sniper-bar {
    position: absolute;
    top: 18px;
    left: 50%;
    transform: translateX(-50%);
    display: flex;
    gap: 10px;
    background: var(--surface);
    border: 1px solid var(--border);
    padding: 8px 12px;
    border-radius: 10px;
    align-items: center;
  }
  .sniper-btn {
    width: 24px;
    height: 24px;
    border-radius: 6px;
    border: 1px solid var(--border);
    background: var(--raised);
    color: var(--text);
    font-size: 11px;
    font-family: monospace;
    display: flex;
    align-items: center;
    justify-content: center;
  }
  .sniper-btn.hover { border-color: var(--amber); background: var(--amber-dim); }
  .sniper-btn.clicked { border-color: var(--green); background: rgba(34,197,94,0.25); color: var(--green); }

  /* Draggable Virtual Window */
  #drag-win {
    position: absolute;
    left: 140px;
    top: 120px;
    width: 280px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 10px;
    box-shadow: 0 12px 32px rgba(0,0,0,0.45);
  }
  #drag-bar {
    padding: 8px 12px;
    background: var(--raised);
    border-bottom: 1px solid var(--border);
    border-radius: 10px 10px 0 0;
    font-size: 12px;
    font-weight: 600;
    display: flex;
    justify-content: space-between;
    color: var(--text);
  }
  #drag-bar.dragging { background: var(--amber-dim); color: var(--amber); }
  #notepad {
    padding: 10px 12px;
    min-height: 92px;
    font-family: monospace;
    font-size: 12px;
    color: var(--text);
    white-space: pre-wrap;
    word-break: break-word;
  }

  /* Scroll & Zoom Test Card */
  #scroll-card {
    position: absolute;
    right: 120px;
    top: 120px;
    width: 250px;
    background: var(--surface);
    border: 1px solid var(--border);
    border-radius: 10px;
    overflow: hidden;
  }
  .card-hdr {
    padding: 8px 12px;
    background: var(--raised);
    border-bottom: 1px solid var(--border);
    font-size: 12px;
    font-weight: 600;
    display: flex;
    justify-content: space-between;
  }
  #scroll-box {
    height: 150px;
    overflow-y: auto;
    padding: 8px 12px;
    font-family: monospace;
    font-size: 11px;
    color: var(--muted);
    line-height: 1.7;
  }

  /* Gesture Toast HUD */
  #gesture-hud {
    position: absolute;
    bottom: 24px;
    left: 50%;
    transform: translateX(-50%);
    background: var(--surface);
    border: 1px solid var(--amber);
    color: var(--amber);
    font-family: monospace;
    font-size: 13px;
    padding: 6px 14px;
    border-radius: 8px;
    opacity: 0;
    transition: opacity 0.2s;
    pointer-events: none;
  }
  #gesture-hud.show { opacity: 1; }

  /* Trail Canvas */
  #trail-canvas {
    position: absolute;
    inset: 0;
    pointer-events: none;
  }

  /* Simulated Mouse Cursor */
  #cursor {
    position: absolute;
    width: 20px;
    height: 20px;
    pointer-events: none;
    z-index: 999;
    transform: translate(-2px, -2px);
  }
  #cursor-ring {
    position: absolute;
    left: -8px;
    top: -8px;
    width: 20px;
    height: 20px;
    border-radius: 50%;
    border: 2px solid var(--amber);
    opacity: 0;
    transition: transform 0.08s, opacity 0.12s;
  }
  #cursor-ring.down { opacity: 1; transform: scale(1.35); }

  /* Right Telemetry Sidebar */
  aside {
    background: var(--surface);
    border-left: 1px solid var(--border);
    display: flex;
    flex-direction: column;
    padding: 12px;
    gap: 10px;
    min-height: 0;
  }
  .sec-title {
    font-size: 11px;
    text-transform: uppercase;
    letter-spacing: 0.06em;
    color: var(--muted);
    font-family: monospace;
  }
  .stat-grid {
    display: grid;
    grid-template-columns: 1fr 1fr;
    gap: 8px;
  }
  .stat-box {
    background: var(--raised);
    border: 1px solid var(--border);
    border-radius: 8px;
    padding: 8px 10px;
    font-family: monospace;
  }
  .stat-box .k { font-size: 10px; color: var(--muted); }
  .stat-box .v { font-size: 16px; font-weight: 700; margin-top: 2px; color: var(--text); }
  .stat-box .v.amber { color: var(--amber); }
  .stat-box .v.green { color: var(--green); }
  #dt-chart {
    width: 100%;
    height: 76px;
    background: var(--raised);
    border: 1px solid var(--border);
    border-radius: 8px;
  }
  #event-log {
    flex: 1;
    background: var(--bg);
    border: 1px solid var(--border);
    border-radius: 8px;
    padding: 8px;
    font-family: monospace;
    font-size: 11px;
    color: var(--muted);
    overflow-y: auto;
    line-height: 1.5;
  }
</style>
</head>
<body>
<header>
  <div class="brand">
    <div id="status-dot" class="dot"></div>
    <span>HID Virtual Mouse &amp; Millisecond Bench</span>
    <span id="conn-label" style="color:var(--muted);font-family:monospace;font-size:12px;">Waiting on __LAN_IP__:7654</span>
  </div>
  <div class="metrics">
    <div class="pill"><span class="lbl">MODE</span><span id="mode-val" class="val accent">WIFI SIM</span></div>
    <div class="pill"><span class="lbl">POS</span><span id="pos-val" class="val">500, 300</span></div>
    <div class="pill"><span class="lbl">BTN</span><span id="btn-val" class="val accent">NONE</span></div>
    <div class="pill"><span class="lbl">ZOOM</span><span id="zoom-val" class="val">100%</span></div>
    <button class="btn" id="btn-bt-mode">Switch to BT Live Capture</button>
    <button class="btn" id="btn-save">Save Data</button>
    <button class="btn" id="btn-center">Center</button>
    <button class="btn" id="btn-reset">Reset</button>
  </div>
</header>

<main>
  <section id="stage">
    <canvas id="trail-canvas"></canvas>

    <div id="ct-tl" class="corner-target">TOP-LEFT</div>
    <div id="ct-tr" class="corner-target">TOP-RIGHT</div>
    <div id="ct-bl" class="corner-target">BOT-LEFT</div>
    <div id="ct-br" class="corner-target">BOT-RIGHT</div>

    <div class="sniper-bar">
      <span style="font-size:11px;color:var(--muted);font-family:monospace;">16-24px Sniper Targets:</span>
      <div class="sniper-btn" data-id="1">1</div>
      <div class="sniper-btn" data-id="2">2</div>
      <div class="sniper-btn" data-id="3">3</div>
      <div class="sniper-btn" data-id="4">4</div>
      <div class="sniper-btn" data-id="5">5</div>
    </div>

    <div id="drag-win">
      <div id="drag-bar"><span>Draggable Window (Hold LMB / Tap-Drag)</span><span id="drag-pos">140,120</span></div>
      <div id="notepad">Type from phone keyboard to test live stream...</div>
    </div>

    <div id="scroll-card">
      <div class="card-hdr"><span>2F Scroll &amp; Pinch Box</span><span id="scroll-val">y=0</span></div>
      <div id="scroll-box"></div>
    </div>

    <div id="gesture-hud">Gesture</div>

    <div id="cursor">
      <div id="cursor-ring"></div>
      <svg width="20" height="20" viewBox="0 0 20 20">
        <path d="M2 2 L16 9 L10 11 L8 17 Z" fill="#f59e0b" stroke="#0f1115" stroke-width="1.5" stroke-linejoin="round"/>
      </svg>
    </div>
  </section>

  <aside>
    <div class="sec-title">Live Millisecond Telemetry</div>
    <div class="stat-grid">
      <div class="stat-box"><div class="k">REPORT RATE</div><div id="stat-hz" class="v green">0 Hz</div></div>
      <div class="stat-box"><div class="k">AVG DELTA</div><div id="stat-avg" class="v amber">0.0 ms</div></div>
      <div class="stat-box"><div class="k">P95 DELTA</div><div id="stat-p95" class="v">0.0 ms</div></div>
      <div class="stat-box"><div class="k">MAX STALL</div><div id="stat-max" class="v">0.0 ms</div></div>
      <div class="stat-box"><div class="k">DROPS (&gt;35ms)</div><div id="stat-drops" class="v">0</div></div>
      <div class="stat-box"><div class="k">PACKETS</div><div id="stat-pkts" class="v">0</div></div>
    </div>

    <div class="sec-title">Inter-Packet Delta (ms, target &le; 14ms)</div>
    <canvas id="dt-chart" width="286" height="76"></canvas>

    <div class="sec-title">Live HID Event Stream</div>
    <div id="event-log"></div>
  </aside>
</main>

<script>
const stage = document.getElementById('stage');
const trailCanvas = document.getElementById('trail-canvas');
const trailCtx = trailCanvas.getContext('2d');
const cursorEl = document.getElementById('cursor');
const cursorRing = document.getElementById('cursor-ring');
const dtCanvas = document.getElementById('dt-chart');
const dtCtx = dtCanvas.getContext('2d');
const eventLog = document.getElementById('event-log');
const scrollBox = document.getElementById('scroll-box');
const notepad = document.getElementById('notepad');
const dragWin = document.getElementById('drag-win');
const dragBar = document.getElementById('drag-bar');
const gestureHud = document.getElementById('gesture-hud');

// Populate scroll box
let lines = [];
for (let i = 1; i <= 60; i++) lines.push(`Line ${String(i).padStart(2,'0')} · Test 2-finger vertical & momentum scroll`);
scrollBox.innerText = lines.join('\n');

let cx = 420, cy = 280;
let btnState = { left: false, right: false, middle: false };
let draggingWin = false;
let dragOffX = 0, dragOffY = 0;
let zoomPct = 100;
let totalPkts = 0;
let dropCount = 0;
let pauseCount = 0;
let maxStallMs = 0;
let btLiveMode = false;
let lastBtMoveMs = null;
let allDeltas = [];
let dtHistory = [];
let moveTimes = [];
let trailPoints = [];
let hudTimer = null;

function resizeTrail() {
  trailCanvas.width = stage.clientWidth;
  trailCanvas.height = stage.clientHeight;
}
window.addEventListener('resize', resizeTrail);
resizeTrail();

function updateCursor() {
  cx = Math.max(0, Math.min(stage.clientWidth - 2, cx));
  cy = Math.max(0, Math.min(stage.clientHeight - 2, cy));
  cursorEl.style.left = cx + 'px';
  cursorEl.style.top = cy + 'px';
  document.getElementById('pos-val').textContent = `${Math.round(cx)}, ${Math.round(cy)}`;

  // Check corner targets
  document.querySelectorAll('.corner-target').forEach(el => {
    const r = el.getBoundingClientRect();
    const sr = stage.getBoundingClientRect();
    const x = cx + sr.left, y = cy + sr.top;
    if (x >= r.left && x <= r.right && y >= r.top && y <= r.bottom) {
      el.classList.add('hit');
    }
  });

  // Hover sniper buttons
  const sr = stage.getBoundingClientRect();
  const ax = cx + sr.left, ay = cy + sr.top;
  document.querySelectorAll('.sniper-btn').forEach(b => {
    const r = b.getBoundingClientRect();
    b.classList.toggle('hover', ax >= r.left && ax <= r.right && ay >= r.top && ay <= r.bottom);
  });

  // Drag window if active
  if (draggingWin) {
    const nx = Math.max(0, Math.min(stage.clientWidth - dragWin.offsetWidth, cx - dragOffX));
    const ny = Math.max(0, Math.min(stage.clientHeight - dragWin.offsetHeight, cy - dragOffY));
    dragWin.style.left = nx + 'px';
    dragWin.style.top = ny + 'px';
    document.getElementById('drag-pos').textContent = `${Math.round(nx)},${Math.round(ny)}`;
  }

  trailPoints.push({ x: cx, y: cy, t: performance.now() });
  if (trailPoints.length > 60) trailPoints.shift();
}

function drawTrail() {
  trailCtx.clearRect(0, 0, trailCanvas.width, trailCanvas.height);
  const now = performance.now();
  trailPoints = trailPoints.filter(p => now - p.t < 450);
  if (trailPoints.length > 1) {
    for (let i = 1; i < trailPoints.length; i++) {
      const a = 1 - (now - trailPoints[i].t) / 450;
      trailCtx.strokeStyle = `rgba(245, 158, 11, ${Math.max(0, a * 0.7)})`;
      trailCtx.lineWidth = 2;
      trailCtx.beginPath();
      trailCtx.moveTo(trailPoints[i-1].x, trailPoints[i-1].y);
      trailCtx.lineTo(trailPoints[i].x, trailPoints[i].y);
      trailCtx.stroke();
    }
  }
  requestAnimationFrame(drawTrail);
}
drawTrail();

function drawDtChart() {
  dtCtx.clearRect(0, 0, dtCanvas.width, dtCanvas.height);
  // 14ms reference line
  const refY = dtCanvas.height - (14 / 40) * dtCanvas.height;
  dtCtx.strokeStyle = 'rgba(34,197,94,0.35)';
  dtCtx.beginPath();
  dtCtx.moveTo(0, refY);
  dtCtx.lineTo(dtCanvas.width, refY);
  dtCtx.stroke();

  if (!dtHistory.length) return;
  const n = dtHistory.length;
  const step = dtCanvas.width / Math.max(1, 79);
  dtCtx.strokeStyle = '#f59e0b';
  dtCtx.lineWidth = 1.6;
  dtCtx.beginPath();
  for (let i = 0; i < n; i++) {
    const v = Math.min(40, dtHistory[i]);
    const x = i * step;
    const y = dtCanvas.height - (v / 40) * dtCanvas.height;
    if (i === 0) dtCtx.moveTo(x, y); else dtCtx.lineTo(x, y);
  }
  dtCtx.stroke();
}

function updateStats() {
  document.getElementById('stat-pkts').textContent = totalPkts;
  document.getElementById('stat-drops').textContent = dropCount;
  document.getElementById('stat-max').textContent = `${maxStallMs.toFixed(1)} ms`;
  const now = performance.now();
  moveTimes = moveTimes.filter(t => now - t <= 1000);
  document.getElementById('stat-hz').textContent = `${moveTimes.length} Hz`;

  if (dtHistory.length) {
    const avg = dtHistory.reduce((a,b) => a + b, 0) / dtHistory.length;
    const sorted = [...dtHistory].sort((a,b) => a - b);
    const p95 = sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 0.95))];
    document.getElementById('stat-avg').textContent = `${avg.toFixed(1)} ms`;
    document.getElementById('stat-p95').textContent = `${p95.toFixed(1)} ms`;
  }
  drawDtChart();
}
setInterval(updateStats, 150);

function logLine(msg) {
  const div = document.createElement('div');
  div.textContent = msg;
  eventLog.appendChild(div);
  if (eventLog.children.length > 60) eventLog.removeChild(eventLog.firstChild);
  eventLog.scrollTop = eventLog.scrollHeight;
}

function showHud(msg) {
  gestureHud.textContent = msg;
  gestureHud.classList.add('show');
  clearTimeout(hudTimer);
  hudTimer = setTimeout(() => gestureHud.classList.remove('show'), 1200);
}

function handleButton(btn, down) {
  btnState[btn] = down;
  const active = Object.keys(btnState).filter(k => btnState[k]).map(k => k.toUpperCase()).join('+') || 'NONE';
  document.getElementById('btn-val').textContent = active;
  cursorRing.classList.toggle('down', down);

  const sr = stage.getBoundingClientRect();
  const ax = cx + sr.left, ay = cy + sr.top;

  if (btn === 'left' && down) {
    // Check sniper click
    document.querySelectorAll('.sniper-btn').forEach(b => {
      const r = b.getBoundingClientRect();
      if (ax >= r.left && ax <= r.right && ay >= r.top && ay <= r.bottom) {
        b.classList.add('clicked');
        showHud(`Sniper target #${b.dataset.id} hit!`);
      }
    });
    // Check drag bar
    const br = dragBar.getBoundingClientRect();
    if (ax >= br.left && ax <= br.right && ay >= br.top && ay <= br.bottom) {
      draggingWin = true;
      dragBar.classList.add('dragging');
      dragOffX = cx - dragWin.offsetLeft;
      dragOffY = cy - dragWin.offsetTop;
    }
  } else if (btn === 'left' && !down) {
    draggingWin = false;
    dragBar.classList.remove('dragging');
  }
}

document.getElementById('btn-bt-mode').onclick = () => {
  btLiveMode = !btLiveMode;
  totalPkts = 0; dropCount = 0; pauseCount = 0; maxStallMs = 0; lastBtMoveMs = null;
  dtHistory = []; allDeltas = []; moveTimes = [];
  document.getElementById('mode-val').textContent = btLiveMode ? 'BT LIVE OS' : 'WIFI SIM';
  document.getElementById('btn-bt-mode').textContent = btLiveMode ? 'Switch to Wi-Fi Sim' : 'Switch to BT Live Capture';
  cursorEl.style.display = btLiveMode ? 'none' : 'block';
  updateStats();
  showHud(btLiveMode ? 'BT Live Capture ON (stats reset): move your Bluetooth cursor over the stage' : 'Wi-Fi Simulator Mode ON (stats reset)');
  logLine(btLiveMode ? '[MODE] Bluetooth OS Pointer Capture ON (clean session)' : '[MODE] Wi-Fi TCP Simulator ON (clean session)');
};

document.getElementById('btn-save').onclick = async () => {
  const sorted = [...allDeltas].sort((a,b) => a - b);
  const avg = allDeltas.length ? allDeltas.reduce((a,b) => a + b, 0) / allDeltas.length : 0;
  const p50 = sorted.length ? sorted[Math.floor(sorted.length * 0.50)] : 0;
  const p95 = sorted.length ? sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 0.95))] : 0;
  const p99 = sorted.length ? sorted[Math.min(sorted.length - 1, Math.floor(sorted.length * 0.99))] : 0;
  const payload = {
    mode: btLiveMode ? 'bluetooth_os_capture' : 'wifi_tcp_sim',
    saved_at: new Date().toISOString(),
    packets: totalPkts,
    samples: allDeltas.length,
    drops_35_to_180ms: dropCount,
    pauses_gt_180ms: pauseCount,
    drops_gt_35ms: dropCount + pauseCount,
    avg_ms: Number(avg.toFixed(2)),
    p50_ms: Number(p50.toFixed(2)),
    p95_ms: Number(p95.toFixed(2)),
    p99_ms: Number(p99.toFixed(2)),
    max_stall_ms: Number(maxStallMs.toFixed(2)),
    recent_deltas_ms: allDeltas.slice(-250)
  };
  try {
    const res = await fetch('/api/save-session', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(payload)
    });
    const out = await res.json();
    showHud(`Saved: ${out.file}`);
    logLine(`[SAVED] ${out.file} (p95=${payload.p95_ms}ms, drops=${dropCount})`);
  } catch (err) {
    showHud('Save failed');
  }
};

stage.addEventListener('pointermove', (e) => {
  if (!btLiveMode) return;
  const events = e.getCoalescedEvents ? e.getCoalescedEvents() : [e];
  const sr = stage.getBoundingClientRect();
  for (const ev of events) {
    const t = ev.timeStamp || performance.now();
    totalPkts++;
    moveTimes.push(performance.now());
    if (lastBtMoveMs !== null) {
      const dt = t - lastBtMoveMs;
      if (dt > 0 && dt < 400) {
        if (dt > 180) {
          pauseCount++;
          logLine(`[PAUSE] ${dt.toFixed(1)} ms (finger lift / scan)`);
        } else {
          dtHistory.push(dt);
          allDeltas.push(Number(dt.toFixed(2)));
          if (dtHistory.length > 80) dtHistory.shift();
          if (dt > maxStallMs) maxStallMs = dt;
          if (dt > 35) {
            dropCount++;
            logLine(`[BT STALL] ${dt.toFixed(1)} ms gap`);
          }
        }
      }
    }
    lastBtMoveMs = t;
    cx = ev.clientX - sr.left;
    cy = ev.clientY - sr.top;
    updateCursor();
  }
});

document.getElementById('btn-center').onclick = () => {
  cx = stage.clientWidth / 2;
  cy = stage.clientHeight / 2;
  updateCursor();
};
document.getElementById('btn-reset').onclick = () => {
  totalPkts = 0; dropCount = 0; pauseCount = 0; maxStallMs = 0; lastBtMoveMs = null;
  dtHistory = []; allDeltas = []; moveTimes = [];
  document.querySelectorAll('.corner-target').forEach(e => e.classList.remove('hit'));
  document.querySelectorAll('.sniper-btn').forEach(e => e.classList.remove('clicked'));
  notepad.textContent = 'Type from phone keyboard to test live stream...';
  eventLog.innerHTML = '';
  updateStats();
};

const es = new EventSource('/events');
es.onmessage = (e) => {
  const ev = JSON.parse(e.data);
  if (ev.type === 'status') {
    document.getElementById('status-dot').classList.toggle('ok', ev.connected);
    document.getElementById('conn-label').textContent = ev.connected ? `Connected: ${ev.addr}` : 'Waiting on __LAN_IP__:7654';
    logLine(ev.connected ? `[LINK] Connected ${ev.addr}` : '[LINK] Disconnected');
  } else if (ev.type === 'move') {
    if (btLiveMode) return;
    totalPkts++;
    moveTimes.push(performance.now());
    if (ev.dt > 0) {
      dtHistory.push(ev.dt);
      allDeltas.push(ev.dt);
      if (dtHistory.length > 80) dtHistory.shift();
      if (ev.dt > maxStallMs) maxStallMs = ev.dt;
      if (ev.dt > 35) dropCount++;
    }
    cx += ev.dx;
    cy += ev.dy;
    updateCursor();
  } else if (ev.type === 'btn') {
    totalPkts++;
    handleButton(ev.btn, ev.down);
    logLine(`[BTN] ${ev.btn} ${ev.down ? 'DOWN' : 'UP'}`);
  } else if (ev.type === 'click') {
    totalPkts++;
    handleButton(ev.btn, true);
    setTimeout(() => handleButton(ev.btn, false), 70);
    logLine(`[CLICK] ${ev.btn}`);
  } else if (ev.type === 'scroll') {
    totalPkts++;
    scrollBox.scrollTop -= ev.wv * 22;
    document.getElementById('scroll-val').textContent = `y=${Math.round(scrollBox.scrollTop)}`;
    logLine(`[SCROLL] v=${ev.wv} h=${ev.wh}`);
  } else if (ev.type === 'combo') {
    totalPkts++;
    showHud(`Gesture / Combo: ${ev.name}`);
    if (ev.name === 'CMD_PLUS' || ev.name === 'CTRL_PLUS') zoomPct = Math.min(200, zoomPct + 10);
    if (ev.name === 'CMD_MINUS' || ev.name === 'CTRL_MINUS') zoomPct = Math.max(50, zoomPct - 10);
    document.getElementById('zoom-val').textContent = `${zoomPct}%`;
    logLine(`[COMBO] ${ev.name}`);
  } else if (ev.type === 'text' || ev.type === 'char_mod') {
    totalPkts++;
    const ch = ev.type === 'text' ? ev.text : ev.ch;
    if (notepad.textContent.startsWith('Type from phone')) notepad.textContent = '';
    notepad.textContent += ch;
    logLine(`[KEY] ${JSON.stringify(ch)}`);
  }
};

updateCursor();
</script>
</body>
</html>
"""


class SimHandler(BaseHTTPRequestHandler):
    def log_message(self, fmt, *args):
        pass

    def do_POST(self):
        if self.path == "/api/save-session":
            length = int(self.headers.get("Content-Length", "0"))
            raw = self.rfile.read(length)
            try:
                data = json.loads(raw.decode("utf-8"))
            except Exception:
                self.send_response(400)
                self.end_headers()
                return
            ts = time.strftime("%Y%m%d_%H%M%S")
            mode = data.get("mode", "session")
            fname = f"{mode}_{ts}.json"
            fpath = os.path.join(LOG_DIR, fname)
            with open(fpath, "w", encoding="utf-8") as f:
                json.dump(data, f, indent=2)
            print(f"[SIM-DATA] Saved {fpath} (p95={data.get('p95_ms')}ms, max={data.get('max_stall_ms')}ms, drops={data.get('drops_gt_35ms')})", flush=True)
            resp = json.dumps({"ok": True, "file": fname, "path": fpath}).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(resp)))
            self.end_headers()
            self.wfile.write(resp)
        else:
            self.send_response(404)
            self.end_headers()

    def do_GET(self):
        if self.path == "/" or self.path.startswith("/?"):
            body = HTML_PAGE.replace("__LAN_IP__", LAN_IP).encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        elif self.path == "/events":
            self.send_response(200)
            self.send_header("Content-Type", "text/event-stream")
            self.send_header("Cache-Control", "no-cache")
            self.send_header("Connection", "keep-alive")
            self.end_headers()
            q = queue.Queue(maxsize=256)
            with clients_lock:
                sse_clients.append(q)
            init_ev = f"data: {json.dumps({'type': 'status', 'connected': connected_phone['addr'] is not None, 'addr': connected_phone['addr']})}\n\n".encode("utf-8")
            try:
                self.wfile.write(init_ev)
                self.wfile.flush()
                while True:
                    try:
                        chunk = q.get(timeout=15)
                        self.wfile.write(chunk)
                        self.wfile.flush()
                    except queue.Empty:
                        self.wfile.write(b": keepalive\n\n")
                        self.wfile.flush()
            except (BrokenPipeError, ConnectionResetError, OSError):
                pass
            finally:
                with clients_lock:
                    if q in sse_clients:
                        sse_clients.remove(q)
        else:
            self.send_response(404)
            self.end_headers()


def main():
    threading.Thread(target=tcp_server_loop, daemon=True).start()
    httpd = ThreadingHTTPServer(("127.0.0.1", HTTP_PORT), SimHandler)
    print(f"[SIM-WEB] Open http://127.0.0.1:{HTTP_PORT} in your browser", flush=True)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass


if __name__ == "__main__":
    main()
