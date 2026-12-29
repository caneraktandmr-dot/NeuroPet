# -*- coding: utf-8 -*-
"""The voice for lines the pets make up themselves: a small local server on the processor (never the graphics card, never the internet).

Same addresses as NeoTTS: GET /health, GET /v1/voices, POST /v1/audio/speech {"input", "voice"} -> wav, POST /v1/system/prepare-exit.
python server.py [--port 18601] [--parent <process id>] [--idle <minutes>]     It ends by itself when the pet is gone or nobody needed it for a while.
"""
import argparse, io, json, os, re, sys, threading, time, traceback, wave
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

a = argparse.ArgumentParser()
a.add_argument('--port', type=int, default=18601)
a.add_argument('--parent', type=int, default=0)
a.add_argument('--idle', type=float, default=10)
a = a.parse_args()
for s in (sys.stdout, sys.stderr): s.reconfigure(encoding='utf-8', errors='backslashreplace', line_buffering=True)
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import psutil
me = psutil.Process()
me.nice(psutil.BELOW_NORMAL_PRIORITY_CLASS)
began = last = time.time()
state = {'ready': False, 'busy': 0}
one = threading.Lock()
LOUD = 0.0437                                                     # like the recorded lines (median, see tools_src/render_neotts.py)


def log(*x): print(time.strftime('%H:%M:%S'), *x)
def leave(why):
    log('ends:', why)
    os._exit(0)


class Voices:
    def __init__(self):
        from concurrent.futures import ThreadPoolExecutor
        import voice_core as c
        self.c = c
        names = [f[:-8] for f in sorted(os.listdir(c.DATA)) if f.endswith('_ref.npz')]
        with ThreadPoolExecutor(3) as pool:                       # the networks load while the text rules get ready
            nets = [pool.submit(c.Meaning)] + [pool.submit(c.Voice, n) for n in names]
            c.text_rules()
            self.meaning, voices = nets[0].result(), [n.result() for n in nets[1:]]
        self.who = dict(zip(names, voices))

    def say(self, name, text, lang=None):
        import numpy as np
        v, c, out, spent = self.who[name], self.c, [], [0, 0, 0]
        text = re.sub(r'（[^）]*）|\([^)]*\)', '', text)           # what she does is not read aloud
        text = re.sub(r"[^\w\s，。？！,.?!:：—…、；;～~'’%°+\-&「」『』《》]+", ' ', text).replace('_', ' ')
        is_tr = lang == 'tr' or (lang is None and c.turkish(text) and not re.search(r'[\u3400-\u9fff]', text))
        english = c.english(text) or is_tr
        for part in c.sentences(text) if english else c.pieces(text):
            part = part.strip()
            if not re.search(r'[\u4e00-\u9fffA-Za-z0-9çğıİöşüÇĞÖŞÜ]', part): continue
            if part[-1] not in c.ENDS: part += '.' if english else '。'
            t = [time.time()]
            phones, means = c.read(part, self.meaning, 'tr' if is_tr else None); t.append(time.time())
            if not len(phones): continue
            tokens = v.say(phones, means); t.append(time.time())
            if not len(tokens): continue
            x = v.wave(tokens, phones); t.append(time.time())
            out += [x / max(1.0, float(np.abs(x).max())), np.zeros(int(v.rate * 0.3), 'f4')]
            for i in range(3): spent[i] += t[i + 1] - t[i]
        if not out: return None
        x = np.concatenate(out)
        x = x * (LOUD / max(1e-4, float(np.sqrt(np.mean(np.square(x))))))
        x = x * min(1.0, 0.97 / max(1e-4, float(np.abs(x).max())))
        f = io.BytesIO()
        with wave.open(f, 'wb') as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(v.rate); w.writeframes((x * 32767).astype('<i2').tobytes())
        log('%s: %.1f s of voice in %.1f s (text %.2f, words %.2f, sound %.2f)' % (name, len(x) / v.rate, sum(spent), *spent))
        return f.getvalue()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *x): pass
    def reply(self, code, body, kind='application/json; charset=utf-8'):
        if not isinstance(body, bytes): body = json.dumps(body, ensure_ascii=False).encode('utf-8')
        try:
            self.send_response(code); self.send_header('Content-Type', kind); self.send_header('Content-Length', str(len(body))); self.end_headers()
            self.wfile.write(body)
        except OSError: pass                                      # nobody waits for the answer any more

    def do_GET(self):
        if self.path == '/health': self.reply(200 if state['ready'] else 503, {'status': 'ok' if state['ready'] else 'loading'})
        elif self.path == '/v1/voices': self.reply(200, [{'name': n} for n in (voice.who if state['ready'] else [])])
        else: self.reply(404, {'detail': 'unknown'})

    def do_POST(self):
        global last
        body = self.rfile.read(min(20000, int(self.headers.get('Content-Length') or 0)))
        if self.path == '/v1/system/prepare-exit':
            self.reply(200, {'status': 'ok'})
            threading.Timer(0.2, leave, ['asked to']).start()
            return
        if self.path != '/v1/audio/speech': return self.reply(404, {'detail': 'unknown'})
        if not state['ready']: return self.reply(503, {'detail': 'loading'})
        try:
            q = json.loads(body.decode('utf-8'))
            text, name = str(q['input'])[:300], str(q.get('voice'))
            lang = str(q.get('lang')) if q.get('lang') else None
            if name not in voice.who: return self.reply(400, {'detail': 'no such voice'})
            state['busy'] += 1
            try:
                with one: wav = voice.say(name, text, lang)
            finally:
                state['busy'] -= 1
                last = time.time()
            if wav: self.reply(200, wav, 'audio/wav')
            else: self.reply(400, {'detail': 'nothing to say'})
        except Exception:
            log(traceback.format_exc())
            self.reply(500, {'detail': 'failed'})


class Server(ThreadingHTTPServer):
    allow_reuse_address = False                                   # with it, Windows would let two servers share the port
    daemon_threads = True


def watch():
    try: parent = psutil.Process(a.parent) if a.parent else None
    except psutil.Error: leave('the pet is gone')
    while True:
        time.sleep(3)
        if parent and not parent.is_running(): leave('the pet is gone')
        if state['ready'] and not state['busy'] and time.time() - last > a.idle * 60: leave('not needed for %g minutes' % a.idle)
        if not state['ready'] and time.time() - began > 300: leave('could not get ready in 5 minutes')


while True:
    try: server = Server(('127.0.0.1', a.port), Handler); break
    except OSError as e:                                          # the one before it is just ending (pet restarted)
        if time.time() - began > 12: leave('port %d is taken (%s)' % (a.port, e))
        time.sleep(0.5)
threading.Thread(target=server.serve_forever, daemon=True).start()
threading.Thread(target=watch, daemon=True).start()
try:
    voice = Voices()
    for n in voice.who: voice.say(n, '嗨，Neuro。')                 # the first line is slow: get it over with
    last = time.time()
    state['ready'] = True
    log('ready after %.1f s, voices: %s, %d MB in memory' % (last - began, ', '.join(voice.who), me.memory_info().rss / 1e6))
except Exception:
    log(traceback.format_exc())
    leave('could not start')
while True: time.sleep(3600)
