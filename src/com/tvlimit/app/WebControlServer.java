package com.tvlimit.app;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class WebControlServer {

    public static final int PORT = 8888;
    private static final long SESSION_TTL_MS = 12 * 3600_000L;

    public interface OnStateChangedListener {
        void onStateChanged();
    }

    private final Context context;
    private final SchedulePrefs prefs;
    private final OnStateChangedListener listener;
    private final ConcurrentHashMap<String, Long> sessions = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final ExecutorService pool = Executors.newCachedThreadPool();

    private volatile boolean running = false;
    private ServerSocket serverSocket;
    private Thread acceptThread;

    public WebControlServer(Context ctx, SchedulePrefs prefs, OnStateChangedListener listener) {
        this.context = ctx.getApplicationContext();
        this.prefs = prefs;
        this.listener = listener;
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        acceptThread = new Thread(() -> {
            try {
                serverSocket = new ServerSocket(PORT);
                serverSocket.setReuseAddress(true);
                while (running) {
                    Socket client = serverSocket.accept();
                    pool.execute(() -> handleClient(client));
                }
            } catch (Throwable ignored) {
            }
        }, "TVLimit-WebServer");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    public synchronized void stop() {
        running = false;
        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (Throwable ignored) {
            }
            serverSocket = null;
        }
    }

    public void invalidateAllSessions() {
        sessions.clear();
    }

    public static String getLocalIpv4Address() {
        try {
            Enumeration<NetworkInterface> ifaces = NetworkInterface.getNetworkInterfaces();
            while (ifaces != null && ifaces.hasMoreElements()) {
                NetworkInterface nif = ifaces.nextElement();
                if (!nif.isUp() || nif.isLoopback()) continue;
                Enumeration<InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress addr = addrs.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        return addr.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            s.setSoTimeout(5000);
            InputStream in = new BufferedInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();

            String requestLine = readLine(in);
            if (requestLine == null || requestLine.isEmpty()) return;

            String[] reqParts = requestLine.split(" ");
            if (reqParts.length < 2) return;
            String method = reqParts[0].trim();
            String path = reqParts[1].trim();
            int qIdx = path.indexOf('?');
            if (qIdx >= 0) path = path.substring(0, qIdx);

            Map<String, String> headers = new HashMap<>();
            String line;
            while ((line = readLine(in)) != null && !line.isEmpty()) {
                int colon = line.indexOf(':');
                if (colon > 0) {
                    headers.put(line.substring(0, colon).trim().toLowerCase(Locale.ROOT),
                            line.substring(colon + 1).trim());
                }
            }

            int contentLength = 0;
            if (headers.containsKey("content-length")) {
                try {
                    contentLength = Integer.parseInt(headers.get("content-length"));
                } catch (NumberFormatException ignored) {
                }
            }

            String body = "";
            if (contentLength > 0 && contentLength <= 65536) {
                byte[] buf = new byte[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = in.read(buf, read, contentLength - read);
                    if (n < 0) break;
                    read += n;
                }
                body = new String(buf, 0, read, StandardCharsets.UTF_8);
            }

            String sid = extractCookie(headers.get("cookie"), "tvlimit_sid");
            boolean authed = isSessionValid(sid);
            if (!authed) {
                String headerPin = headers.get("x-pin");
                if (headerPin != null && headerPin.trim().equals(prefs.getPin())) {
                    authed = true;
                }
            }

            String acceptLang = headers.get("accept-language");
            boolean isBg = (acceptLang != null && !acceptLang.isEmpty())
                    ? acceptLang.toLowerCase(Locale.ROOT).startsWith("bg")
                    : L.isBg();

            if ("GET".equals(method) && "/".equals(path)) {
                sendResponse(out, 200, "text/html; charset=utf-8", buildHtmlPage(isBg), null);
                return;
            }

            if ("POST".equals(method) && "/api/login".equals(path)) {
                JSONObject req = new JSONObject(body.isEmpty() ? "{}" : body);
                String pin = req.optString("pin", "").trim();
                if (pin.equals(prefs.getPin())) {
                    String newSid = generateToken();
                    sessions.put(newSid, System.currentTimeMillis() + SESSION_TTL_MS);
                    String cookie = "tvlimit_sid=" + newSid + "; Path=/; HttpOnly; SameSite=Strict";
                    sendResponse(out, 200, "application/json; charset=utf-8", "{\"ok\":true}", cookie);
                } else {
                    try { Thread.sleep(700); } catch (InterruptedException ignored) {}
                    String errMsg = isBg ? "Грешен PIN код" : "Incorrect PIN";
                    sendResponse(out, 401, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"" + errMsg + "\"}", null);
                }
                return;
            }

            if ("POST".equals(method) && "/api/logout".equals(path)) {
                if (sid != null) sessions.remove(sid);
                String cookie = "tvlimit_sid=; Path=/; Max-Age=0; HttpOnly; SameSite=Strict";
                sendResponse(out, 200, "application/json; charset=utf-8", "{\"ok\":true}", cookie);
                return;
            }

            // Everything else requires valid PIN session!
            if (!authed) {
                String errMsg = isBg ? "Изисква се PIN" : "PIN required";
                sendResponse(out, 401, "application/json; charset=utf-8", "{\"ok\":false,\"error\":\"" + errMsg + "\"}", null);
                return;
            }

            if ("GET".equals(method) && "/api/state".equals(path)) {
                sendResponse(out, 200, "application/json; charset=utf-8", buildStateJson(isBg).toString(), null);
                return;
            }

            if ("POST".equals(method) && "/api/action".equals(path)) {
                JSONObject req = new JSONObject(body.isEmpty() ? "{}" : body);
                handleAction(req);
                if (listener != null) listener.onStateChanged();
                sendResponse(out, 200, "application/json; charset=utf-8", buildStateJson(isBg).toString(), null);
                return;
            }

            sendResponse(out, 404, "application/json; charset=utf-8", "{\"error\":\"Not found\"}", null);
        } catch (Throwable ignored) {
        }
    }

    private void handleAction(JSONObject req) throws Exception {
        String type = req.optString("type", "");
        switch (type) {
            case "toggle_enabled":
                prefs.setEnabled(req.optBoolean("value", true));
                break;
            case "set_mode":
                prefs.setScheduleMode(req.optInt("value", SchedulePrefs.MODE_WEEKDAY_WEEKEND));
                break;
            case "quick_unlock":
                int mins = req.optInt("minutes", 30);
                if (mins < 0) {
                    prefs.setTempUnlockUntilEndOfDay();
                } else {
                    prefs.setTempUnlockMinutes(mins);
                }
                break;
            case "clear_unlock":
                prefs.clearTempUnlock();
                break;
            case "force_lock":
                prefs.setForceLockUntilEndOfDay();
                break;
            case "clear_force_lock":
                prefs.clearForceLock();
                break;
            case "reset_usage":
                prefs.resetUsedSecondsToday();
                break;
            case "set_daily_limit":
                prefs.setDailyLimitEnabled(req.optBoolean("enabled", true));
                if (req.has("weekdayMin")) prefs.setWeekdayLimitMin(req.optInt("weekdayMin", 120));
                if (req.has("weekendMin")) prefs.setWeekendLimitMin(req.optInt("weekendMin", 180));
                break;
            case "toggle_warning":
                prefs.setWarningEnabled(req.optBoolean("value", true));
                break;
            case "toggle_settings_protect":
                prefs.setSettingsProtectionEnabled(req.optBoolean("value", true));
                break;
            case "add_range": {
                String slot = req.optString("slot", "wd");
                int start = req.optInt("startMin", 480);
                int end = req.optInt("endMin", 570);
                List<SchedulePrefs.TimeRange> list = new ArrayList<>(prefs.getRanges(slot));
                list.add(new SchedulePrefs.TimeRange(start, end));
                prefs.saveRanges(slot, list);
                break;
            }
            case "update_range": {
                String slot = req.optString("slot", "wd");
                int index = req.optInt("index", -1);
                int start = req.optInt("startMin", 480);
                int end = req.optInt("endMin", 570);
                List<SchedulePrefs.TimeRange> list = new ArrayList<>(prefs.getRanges(slot));
                if (index >= 0 && index < list.size()) {
                    list.set(index, new SchedulePrefs.TimeRange(start, end));
                    prefs.saveRanges(slot, list);
                }
                break;
            }
            case "del_range": {
                String slot = req.optString("slot", "wd");
                int index = req.optInt("index", -1);
                List<SchedulePrefs.TimeRange> list = new ArrayList<>(prefs.getRanges(slot));
                if (index >= 0 && index < list.size()) {
                    list.remove(index);
                    prefs.saveRanges(slot, list);
                }
                break;
            }
            case "clear_slot": {
                String slot = req.optString("slot", "wd");
                prefs.saveRanges(slot, Collections.<SchedulePrefs.TimeRange>emptyList());
                break;
            }
            case "preset_morning_evening": {
                String slot = req.optString("slot", "wd");
                List<SchedulePrefs.TimeRange> list = new ArrayList<>();
                list.add(new SchedulePrefs.TimeRange(8 * 60, 9 * 60 + 30));
                list.add(new SchedulePrefs.TimeRange(18 * 60, 20 * 60));
                prefs.saveRanges(slot, list);
                break;
            }
            case "copy_weekdays": {
                String from = req.optString("from", "d0");
                List<SchedulePrefs.TimeRange> list = prefs.getRanges(from);
                for (int d = 0; d < 5; d++) {
                    prefs.saveRanges("d" + d, list);
                }
                break;
            }
        }
    }

    private JSONObject buildStateJson(boolean bg) throws Exception {
        JSONObject j = new JSONObject();
        SchedulePrefs.EvalResult eval = prefs.evaluateNow(bg);
        int todayIdx = SchedulePrefs.getDayIndex(Calendar.getInstance());
        j.put("ok", true);
        j.put("enabled", prefs.isEnabled());
        j.put("locked", eval.locked);
        j.put("reason", eval.reason != null ? eval.reason : "");
        j.put("nextUnlock", eval.nextUnlockText != null ? eval.nextUnlockText : "");
        j.put("isTempUnlock", eval.isTempUnlock);
        j.put("tempRemainingMin", eval.isTempUnlock ? Math.max(1, eval.remainingSeconds / 60) : 0);
        j.put("isForceLocked", prefs.isForceLockedNow());
        j.put("usedMin", prefs.getUsedSecondsToday() / 60);
        j.put("todayLimitMin", prefs.getLimitMinutesForDayIndex(todayIdx));
        j.put("todayName", L.dayName(bg, todayIdx));
        j.put("mode", prefs.getScheduleMode());
        j.put("dailyLimitEnabled", prefs.isDailyLimitEnabled());
        j.put("weekdayLimitMin", prefs.getWeekdayLimitMin());
        j.put("weekendLimitMin", prefs.getWeekendLimitMin());
        j.put("warningEnabled", prefs.isWarningEnabled());
        j.put("settingsProtect", prefs.isSettingsProtectionEnabled());

        JSONObject slots = new JSONObject();
        String[] keys = {"wd", "we", "d0", "d1", "d2", "d3", "d4", "d5", "d6"};
        for (String k : keys) {
            JSONArray arr = new JSONArray();
            for (SchedulePrefs.TimeRange r : prefs.getRanges(k)) {
                JSONObject ro = new JSONObject();
                ro.put("startMin", r.startMin);
                ro.put("endMin", r.endMin);
                ro.put("label", r.format());
                arr.put(ro);
            }
            slots.put(k, arr);
        }
        j.put("slots", slots);
        return j;
    }

    private boolean isSessionValid(String sid) {
        if (sid == null || sid.isEmpty()) return false;
        Long exp = sessions.get(sid);
        if (exp == null) return false;
        if (System.currentTimeMillis() > exp) {
            sessions.remove(sid);
            return false;
        }
        return true;
    }

    private String generateToken() {
        byte[] b = new byte[24];
        random.nextBytes(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : b) {
            sb.append(String.format(Locale.US, "%02x", x & 0xff));
        }
        return sb.toString();
    }

    private String extractCookie(String cookieHeader, String name) {
        if (cookieHeader == null) return null;
        String[] parts = cookieHeader.split(";");
        for (String p : parts) {
            String[] kv = p.trim().split("=", 2);
            if (kv.length == 2 && name.equals(kv[0].trim())) {
                return kv[1].trim();
            }
        }
        return null;
    }

    private String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1) {
            if (c == '\r') {
                in.mark(1);
                int next = in.read();
                if (next != '\n' && next != -1) in.reset();
                break;
            }
            if (c == '\n') break;
            baos.write(c);
            if (baos.size() > 8192) break;
        }
        if (c == -1 && baos.size() == 0) return null;
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    private void sendResponse(OutputStream out, int code, String contentType, String body, String setCookie) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String statusText = (code == 200) ? "OK" : (code == 401 ? "Unauthorized" : "Not Found");
        StringBuilder hdr = new StringBuilder();
        hdr.append("HTTP/1.1 ").append(code).append(" ").append(statusText).append("\r\n");
        hdr.append("Content-Type: ").append(contentType).append("\r\n");
        hdr.append("Content-Length: ").append(bytes.length).append("\r\n");
        hdr.append("Cache-Control: no-store\r\n");
        if (setCookie != null) {
            hdr.append("Set-Cookie: ").append(setCookie).append("\r\n");
        }
        hdr.append("Connection: close\r\n\r\n");
        out.write(hdr.toString().getBytes(StandardCharsets.UTF_8));
        out.write(bytes);
        out.flush();
    }

    private String buildHtmlPage(boolean bg) {
        return "<!DOCTYPE html><html lang='" + (bg ? "bg" : "en") + "'><head><meta charset='utf-8'>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<title>TV Limit — " + (bg ? "Управление" : "Control Panel") + "</title>"
                + "<style>"
                + "*{box-sizing:border-box;font-family:system-ui,-apple-system,sans-serif}"
                + "body{margin:0;background:#0f172a;color:#f8fafc;padding:16px}"
                + ".wrap{max-width:680px;margin:0 auto}"
                + ".card{background:#162033;border:1px solid #293548;border-radius:14px;padding:16px;margin-bottom:14px}"
                + "h1{margin:0 0 12px;font-size:22px;color:#38bdf8;display:flex;justify-content:space-between;align-items:center}"
                + "h2{margin:0 0 10px;font-size:16px;color:#38bdf8}"
                + ".row{display:flex;flex-wrap:wrap;gap:8px;align-items:center;margin-top:8px}"
                + "button{background:#1e293b;color:#f8fafc;border:1px solid #334155;border-radius:10px;padding:10px 14px;font-size:14px;font-weight:600;cursor:pointer}"
                + "button.primary{background:#0369a1;border-color:#38bdf8}"
                + "button.danger{background:#7f1d1d;border-color:#ef4444}"
                + "button.small{padding:6px 10px;font-size:13px}"
                + "input[type=password],input[type=number],select{background:#0f172a;color:#f8fafc;border:1px solid #38bdf8;border-radius:10px;padding:9px 10px;font-size:15px}"
                + ".toast{position:fixed;bottom:18px;right:18px;background:#14532d;color:#4ade80;border:1px solid #4ade80;padding:10px 16px;border-radius:10px;font-weight:700;display:none}"
                + ".range-row{display:flex;flex-wrap:wrap;gap:8px;align-items:center;background:#0f172a;border:1px solid #293548;border-radius:10px;padding:8px 10px;margin-top:8px}"
                + ".pin-box{max-width:340px;margin:60px auto;text-align:center}"
                + ".pin-box input{width:180px;text-align:center;font-size:26px;letter-spacing:10px}"
                + ".err{color:#f87171;margin-top:10px;min-height:20px;font-size:14px}"
                + ".badge{display:inline-block;padding:4px 10px;border-radius:999px;font-size:13px;font-weight:700}"
                + ".ok{background:#14532d;color:#4ade80}.lock{background:#7f1d1d;color:#fca5a5}.warn{background:#78350f;color:#fde68a}"
                + ".slot{border-top:1px solid #293548;padding-top:10px;margin-top:10px}"
                + ".muted{color:#94a3b8;font-size:13px}"
                + "</style></head><body><div class='wrap'>"
                + "<div id='loginView' class='card pin-box' style='display:none'>"
                + "<h1 style='justify-content:center'>TV Limit</h1>"
                + "<p class='muted'>" + (bg ? "Въведи родителски PIN код" : "Enter parental PIN") + "</p>"
                + "<input id='pinInput' type='password' inputmode='numeric' maxlength='4' placeholder='••••' autocomplete='off'>"
                + "<div class='row' style='justify-content:center;margin-top:14px'><button class='primary' onclick='doLogin()'>" + (bg ? "Вход" : "Sign in") + "</button></div>"
                + "<div id='loginErr' class='err'></div></div>"
                + "<div id='appView' style='display:none'>"
                + "<h1><span>TV Limit</span><button class='small' onclick='doLogout()'>" + (bg ? "Изход" : "Sign out") + "</button></h1>"
                + "<div id='statusCard' class='card'></div>"
                + "<div class='card'><h2>" + (bg ? "Бързо управление за днес" : "Quick control for today") + "</h2>"
                + "<div class='row'>"
                + "<button class='primary' onclick=\"act({type:'quick_unlock',minutes:15})\">" + (bg ? "+15 мин" : "+15 min") + "</button>"
                + "<button class='primary' onclick=\"act({type:'quick_unlock',minutes:30})\">" + (bg ? "+30 мин" : "+30 min") + "</button>"
                + "<button class='primary' onclick=\"act({type:'quick_unlock',minutes:60})\">" + (bg ? "+1 час" : "+1 hour") + "</button>"
                + "<button class='primary' onclick=\"act({type:'quick_unlock',minutes:120})\">" + (bg ? "+2 часа" : "+2 hours") + "</button>"
                + "<button onclick=\"act({type:'quick_unlock',minutes:-1})\">" + (bg ? "До края на деня" : "Until end of day") + "</button>"
                + "<button class='danger' onclick=\"act({type:'force_lock'})\">" + (bg ? "Заключи веднага" : "Lock now") + "</button>"
                + "</div></div>"
                + "<div id='schedCard' class='card'></div>"
                + "<div id='limitCard' class='card'></div>"
                + "</div><div id='toast' class='toast'>✓ " + (bg ? "Запазено" : "Saved") + "</div></div>"
                + "<script>"
                + "const BG=" + (bg ? "true" : "false") + ";"
                + "const T=(b,e)=>BG?b:e;"
                + "const DAYS=BG?['Понеделник','Вторник','Сряда','Четвъртък','Петък','Събота','Неделя']:['Monday','Tuesday','Wednesday','Thursday','Friday','Saturday','Sunday'];"
                + "let ST=null,toastT=null;"
                + "function flashSaved(){const t=document.getElementById('toast');t.style.display='block';clearTimeout(toastT);toastT=setTimeout(()=>t.style.display='none',1600);}"
                + "function fmtMin(m){if(m>=1440)return '24:00';const h=String(Math.floor(m/60)).padStart(2,'0');const mm=String(m%60).padStart(2,'0');return h+':'+mm;}"
                + "function buildTimeOpts(sel,allow24){let o='';const max=allow24?1440:1425;for(let m=0;m<=max;m+=15){o+='<option value=\"'+m+'\"'+(m===sel?' selected':'')+'>'+fmtMin(m)+'</option>';}return o;}"
                + "document.getElementById('pinInput').addEventListener('keydown',e=>{if(e.key==='Enter')doLogin();});"
                + "async function loadState(){const r=await fetch('/api/state');if(r.status===401){showLogin();return;}ST=await r.json();showApp();render();}"
                + "function showLogin(){document.getElementById('loginView').style.display='block';document.getElementById('appView').style.display='none';document.getElementById('pinInput').focus();}"
                + "function showApp(){document.getElementById('loginView').style.display='none';document.getElementById('appView').style.display='block';}"
                + "async function doLogin(){const pin=document.getElementById('pinInput').value;const r=await fetch('/api/login',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({pin})});if(r.ok){document.getElementById('pinInput').value='';document.getElementById('loginErr').textContent='';loadState();}else{const j=await r.json();document.getElementById('loginErr').textContent=j.error||T('Грешен PIN','Incorrect PIN');document.getElementById('pinInput').value='';}}"
                + "async function doLogout(){await fetch('/api/logout',{method:'POST'});showLogin();}"
                + "async function act(payload){const r=await fetch('/api/action',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(payload)});if(r.status===401){showLogin();return;}ST=await r.json();render();flashSaved();}"
                + "function updRange(slot,idx){const s=parseInt(document.getElementById('rs_'+slot+'_'+idx).value);const e=parseInt(document.getElementById('re_'+slot+'_'+idx).value);act({type:'update_range',slot,index:idx,startMin:s,endMin:e});}"
                + "function addDefaultRange(slot){const list=ST.slots[slot]||[];const s=list.length===0?480:1080;const e=list.length===0?570:1200;act({type:'add_range',slot,startMin:s,endMin:e});}"
                + "function render(){"
                + "  const badge=ST.locked?\"<span class='badge lock'>\"+T('ЗАКЛЮЧЕН','LOCKED')+\"</span>\":(ST.isTempUnlock?\"<span class='badge warn'>\"+T('БОНУС (~'+ST.tempRemainingMin+' мин)','BONUS (~'+ST.tempRemainingMin+' min)')+\"</span>\":\"<span class='badge ok'>\"+T('РАЗРЕШЕН','ALLOWED')+\"</span>\");"
                + "  let sh='<h2>'+T('Статус','Status')+' — '+ST.todayName+'</h2><div>'+badge+' <span class=\"muted\">'+ST.reason+(ST.nextUnlock?' • '+T('Следващо: ','Next: ')+ST.nextUnlock:'')+'</span></div>';"
                + "  sh+='<div class=\"muted\" style=\"margin-top:8px\">'+T('Гледано днес: ','Watched today: ')+'<b>'+ST.usedMin+' '+T('мин','min')+'</b>'+(ST.dailyLimitEnabled?' / '+ST.todayLimitMin+' '+T('мин','min'):T(' (лимитът е изкл.)',' (limit off)'))+'</div>';"
                + "  sh+='<div class=\"row\">';"
                + "  sh+='<button class=\"'+(ST.enabled?'primary':'')+'\" onclick=\"act({type:\\'toggle_enabled\\',value:'+(!ST.enabled)+'})\">'+T('Ограничение: ','Restriction: ')+(ST.enabled?T('ВКЛ','ON'):T('ИЗКЛ','OFF'))+'</button>';"
                + "  if(ST.isTempUnlock)sh+='<button onclick=\"act({type:\\'clear_unlock\\'})\">'+T('Спри бонуса','End bonus')+'</button>';"
                + "  if(ST.isForceLocked)sh+='<button class=\"primary\" onclick=\"act({type:\\'clear_force_lock\\'})\">'+T('Отмени ръчното заключване','Cancel manual lock')+'</button>';"
                + "  sh+='<button onclick=\"act({type:\\'reset_usage\\'})\">'+T('Нулирай днешното време','Reset today')+'</button>';"
                + "  sh+='</div>';"
                + "  document.getElementById('statusCard').innerHTML=sh;"
                + "  let sc='<h2>'+T('Работни часове (промяната се запазва веднага)','Allowed hours (auto-saved)')+'</h2><div class=\"row\">';"
                + "  sc+='<button class=\"'+(ST.mode===0?'primary':'')+'\" onclick=\"act({type:\\'set_mode\\',value:0})\">'+T('Делници / Уикенд','Weekdays / Weekend')+'</button>';"
                + "  sc+='<button class=\"'+(ST.mode===1?'primary':'')+'\" onclick=\"act({type:\\'set_mode\\',value:1})\">'+T('По отделни дни','Per day')+'</button></div>';"
                + "  const rows=ST.mode===0?[['wd',T('Делници (Пон–Пет)','Weekdays (Mon–Fri)')],['we',T('Уикенд (Съб–Нед)','Weekend (Sat–Sun)')]]:DAYS.map((n,i)=>['d'+i,n]);"
                + "  for(const [k,name] of rows){"
                + "    const list=ST.slots[k]||[];"
                + "    sc+='<div class=\"slot\"><b>'+name+'</b>';"
                + "    if(!list.length)sc+='<div class=\"muted\" style=\"margin-top:6px\">'+T('Забранено целия ден','Blocked all day')+'</div>';"
                + "    list.forEach((r,idx)=>{"
                + "      sc+='<div class=\"range-row\"><span>'+T('От','From')+'</span><select id=\"rs_'+k+'_'+idx+'\" onchange=\"updRange(\\''+k+'\\','+idx+')\">'+buildTimeOpts(r.startMin,false)+'</select>';"
                + "      sc+='<span>'+T('до','to')+'</span><select id=\"re_'+k+'_'+idx+'\" onchange=\"updRange(\\''+k+'\\','+idx+')\">'+buildTimeOpts(r.endMin,true)+'</select>';"
                + "      sc+='<button class=\"small danger\" onclick=\"act({type:\\'del_range\\',slot:\\''+k+'\\',index:'+idx+'})\">'+T('Изтрий','Delete')+'</button></div>';"
                + "    });"
                + "    sc+='<div class=\"row\">';"
                + "    sc+='<button class=\"primary small\" onclick=\"addDefaultRange(\\''+k+'\\')\">'+T('+ Добави интервал','+ Add interval')+'</button>';"
                + "    sc+='<button class=\"small\" onclick=\"act({type:\\'preset_morning_evening\\',slot:\\''+k+'\\'})\">'+T('Сутрин+Вечер','Morning+Evening')+'</button>';"
                + "    sc+='<button class=\"small danger\" onclick=\"act({type:\\'clear_slot\\',slot:\\''+k+'\\'})\">'+T('Забрани деня','Block day')+'</button>';"
                + "    if(k.startsWith('d'))sc+='<button class=\"small\" onclick=\"act({type:\\'copy_weekdays\\',from:\\''+k+'\\'})\">'+T('Копирай Пон–Пет','Copy Mon–Fri')+'</button>';"
                + "    sc+='</div></div>';"
                + "  }"
                + "  document.getElementById('schedCard').innerHTML=sc;"
                + "  let lc='<h2>'+T('Дневен лимит и защити','Daily limit & protection')+'</h2><div class=\"row\">';"
                + "  lc+='<button class=\"'+(ST.dailyLimitEnabled?'primary':'')+'\" onclick=\"act({type:\\'set_daily_limit\\',enabled:'+(!ST.dailyLimitEnabled)+'})\">'+T('Дневен лимит: ','Daily limit: ')+(ST.dailyLimitEnabled?T('ВКЛ','ON'):T('ИЗКЛ','OFF'))+'</button>';"
                + "  lc+='<button class=\"'+(ST.warningEnabled?'primary':'')+'\" onclick=\"act({type:\\'toggle_warning\\',value:'+(!ST.warningEnabled)+'})\">'+T('Предупреждение 5м: ','5m warning: ')+(ST.warningEnabled?T('ВКЛ','ON'):T('ИЗКЛ','OFF'))+'</button>';"
                + "  lc+='<button class=\"'+(ST.settingsProtect?'primary':'')+'\" onclick=\"act({type:\\'toggle_settings_protect\\',value:'+(!ST.settingsProtect)+'})\">'+T('Защита Настройки/Изтриване: ','Protect Settings/Uninstall: ')+(ST.settingsProtect?T('ВКЛ','ON'):T('ИЗКЛ','OFF'))+'</button></div>';"
                + "  if(ST.dailyLimitEnabled){"
                + "    lc+='<div class=\"row\" style=\"margin-top:12px\">'+T('Делници (мин): ','Weekdays (min): ')+'<input id=\"wdLim\" type=\"number\" min=\"15\" max=\"1440\" step=\"15\" value=\"'+ST.weekdayLimitMin+'\" style=\"width:90px\">';"
                + "    lc+=T('Уикенд (мин): ','Weekend (min): ')+'<input id=\"weLim\" type=\"number\" min=\"15\" max=\"1440\" step=\"15\" value=\"'+ST.weekendLimitMin+'\" style=\"width:90px\">';"
                + "    lc+='<button class=\"primary small\" onclick=\"act({type:\\'set_daily_limit\\',enabled:true,weekdayMin:parseInt(wdLim.value),weekendMin:parseInt(weLim.value)})\">'+T('Запази лимитите','Save limits')+'</button></div>';"
                + "  }"
                + "  document.getElementById('limitCard').innerHTML=lc;"
                + "}"
                + "loadState();"
                + "</script></body></html>";
    }
}
