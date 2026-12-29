# -*- coding: utf-8 -*-
"""Reads short lines aloud with the two voices of the installed NeoTTS, on the processor only and with little memory (no PyTorch).

The networks, the text rules and the way of sampling are those of NeoTTS (GPT-SoVITS v2); prepare.py turned them into small files.
Nothing in the NeoTTS folder is changed, and nothing is ever downloaded.
"""
import io, mmap, os, pickle, re, sys, time, types

ROOT = os.environ.get('NEOTTS_ROOT', 'D:/NeoTTS/neo-tts').replace('\\', '/')
DATA = os.environ.get('CPU_VOICE_DATA', 'D:/NeoTTS/cpu_voice').replace('\\', '/')
BERT = ROOT + '/pretrained_models/chinese-roberta-wwm-ext-large'
os.environ['CUDA_VISIBLE_DEVICES'] = '-1'
os.environ.setdefault('NLTK_DATA', os.path.dirname(ROOT) + '/nltk_data')
os.environ.setdefault('OPENBLAS_NUM_THREADS', '1')                # each of its threads reserves memory, and nobody uses them here
for p in (ROOT, ROOT + '/GPT_SoVITS'):
    if p not in sys.path: sys.path.append(p)

import numpy as np
import onnxruntime

onnxruntime.set_default_logger_severity(3)
Session = onnxruntime.InferenceSession
rnd = np.random.default_rng()


def network(path, threads, keep=False):
    o = onnxruntime.SessionOptions()
    o.intra_op_num_threads = threads
    o.enable_cpu_mem_arena = o.enable_mem_pattern = keep          # memory kept for the next step or line
    o.add_session_config_entry('session.intra_op.allow_spinning', '0')      # waiting threads must not burn the processor
    o.add_session_config_entry('session.model_external_initializers_file_folder_path', os.path.dirname(path))
    with open(path, 'rb') as f: data = f.read()                   # onnxruntime's own reading pushes the file out of Windows' cache: every start would wait for the disk
    net = Session(data, sess_options=o, providers=['CPUExecutionProvider'])
    net._model_bytes = None                                       # it would keep the whole file in memory for a restart that never comes
    return net


# ---------------------------------------------------------------- the three networks

class Meaning:
    """The Chinese language model: what each character means here (for the melody of the sentence)."""
    def __init__(self):
        self.words, self.places = (np.load(DATA + '/bert_%s.npy' % n, mmap_mode='r') for n in ('words', 'places'))
        self.net = network(DATA + '/bert.onnx', 4)
        self.tokens = Tokens()

    def __call__(self, text):
        ids = self.tokens.ids(text)
        return self.net.run(None, {'x': (self.words[ids].astype('f4') + self.places[:len(ids)])[None]})[0][0, 1:-1]


class Voice:
    LONGEST = 400                                                 # 16 s in one go

    def __init__(self, name):
        f = np.load('%s/%s.npz' % (DATA, name))
        self.f = {k: f[k] for k in f.files}
        self.rate, self.top_k, self.heat = int(self.f['rate']), int(self.f['top_k']), float(self.f['temperature'])
        self.gpt = network('%s/%s_gpt.onnx' % (DATA, name), 2, True)      # more threads only get in each other's way
        self.sound = network('%s/%s_sound.onnx' % (DATA, name), 4)
        self.layers = [(i.name, i.shape) for i in self.gpt.get_inputs()][3:]

    def start(self, phones, meaning, room):
        """Reads the text and the reference, with room for so many more tokens; returns the first scores."""
        f = self.f
        phones = np.concatenate([f['phones'], phones])
        meaning = np.concatenate([np.zeros((len(f['phones']), meaning.shape[1]), 'f4'), meaning])
        nx, ny = len(phones), len(f['prompt'])
        x = np.concatenate([f['text'][phones] + meaning @ f['mean_w'] + f['mean_b'] + f['text_scale'] * f['places'][:nx], f['sounds'][f['prompt']] + f['sound_scale'] * f['places'][:ny]])
        room += nx + ny
        see = np.full((nx + ny, room), -1e9, 'f4')
        see[:, :nx] = 0                                           # everything sees the whole text, the sounds also see what came before them
        see[nx:, nx:nx + ny][np.tril_indices(ny)] = 0
        self.io, self.seen, self.memory = self.gpt.io_binding(), 0, []
        self.io.bind_output('scores')                             # first of the outputs, see step()
        for n, s in self.layers:
            v = onnxruntime.OrtValue.ortvalue_from_numpy(np.zeros([room if isinstance(x, str) else x for x in s], 'f4'))
            self.io.bind_ortvalue_input(n, v); self.io.bind_ortvalue_output(n + '_', v)
            self.memory.append(v)
        first = self.step(x, see)
        self.see = see[-1:]
        return first

    def step(self, x, see=None):
        """New inputs in, scores for the next token out."""
        if see is None:
            see = self.see
            see[0, self.seen] = 0
        x, see, at = x[None].astype('f4'), see[None, None], np.arange(self.seen, self.seen + len(x), dtype='i8')
        self.io.bind_cpu_input('x', x); self.io.bind_cpu_input('mask', see); self.io.bind_cpu_input('at', at)
        self.gpt.run_with_iobinding(self.io)
        self.seen += len(at)
        return self.io.get_outputs()[0].numpy()[0, 0]

    def say(self, phones, meaning, penalty=1.35):
        """The voice's own tokens for these sounds."""
        f, end = self.f, len(self.f['sounds']) - 1
        said = list(f['prompt'])
        first = len(said)
        longest = min(self.LONGEST, 40 + 14 * len(phones))
        scores = self.start(phones, meaning, longest)
        for i in range(longest):
            s = scores if i >= 11 else scores[:-1]                # not over before 0.4 s
            old = np.unique(said)
            s[old] = np.where(s[old] < 0, s[old] * penalty, s[old] / penalty)
            best = np.argpartition(s, -self.top_k)[-self.top_k:]
            p = np.exp((s[best] - s[best].max()) / self.heat)
            one = int(best[np.argmax(p / rnd.exponential(size=len(p)))])
            if one == end or best[np.argmax(p)] == end: break
            said.append(one)
            if i < longest - 1: scores = self.step(f['sounds'][[one]] + f['sound_scale'] * f['places'][[len(said) - 1]])
        self.io = self.memory = None
        return np.array(said[first:], 'i8')

    def wave(self, tokens, phones, noise=None):
        if noise is None: noise = rnd.standard_normal((1, 192, 2 * len(tokens)), 'f4')
        return self.sound.run(None, {'tokens': tokens[None, None], 'phones': phones[None], 'who': self.f['who'], 'noise': noise})[0]


# ---------------------------------------------------------------- text

class Tokens:
    """The tokenizer of the Chinese model without the transformers package."""
    def __init__(self, *_, **__):
        from tokenizers import Tokenizer
        self.t = Tokenizer.from_file(BERT + '/tokenizer.json')

    def ids(self, text): return self.t.encode(text).ids
    def tokenize(self, text): return self.t.encode(text, add_special_tokens=False).tokens
    def convert_tokens_to_ids(self, tokens): return [self.t.token_to_id('[UNK]') if self.t.token_to_id(x) is None else self.t.token_to_id(x) for x in tokens]
    @classmethod
    def from_pretrained(cls, *_, **__): return cls()


class Words:
    """A dictionary that stays on the disk (prepare.py sorts it). As Python objects the four of them would take 400 MB."""
    def __init__(self, name, value):
        with open('%s/words_%s.bin' % (DATA, name), 'rb') as f: m = memoryview(mmap.mmap(f.fileno(), 0, access=mmap.ACCESS_READ))
        self.n = int.from_bytes(m[:4], 'little')
        self.at, self.m = m[4:8 + 4 * self.n].cast('I'), m[8 + 4 * self.n:]
        self.value, self.own = value, {}

    def get(self, word, other=None):
        if word in self.own: return other if self.own[word] is None else self.own[word]
        w, a, b = word.encode('utf-8', 'replace'), 0, self.n
        while a < b:
            i = (a + b) // 2
            key, _, value = bytes(self.m[self.at[i]:self.at[i + 1]]).partition(b'\t')
            if key == w: return self.value(value.decode('utf-8'))
            if key < w: a = i + 1
            else: b = i
        return other

    def __contains__(self, word): return self.get(word) is not None
    def __getitem__(self, word):
        v = self.get(word)
        if v is None: raise KeyError(word)
        return v
    def __setitem__(self, word, v): self.own[word] = v
    def __delitem__(self, word): self.own[word] = None
    def update(self, d): self.own.update(d)


def light_dictionaries():
    """Lets the packages for Chinese and English words use the dictionaries on the disk."""
    import jieba, nltk, wordsegment, g2p_en.g2p
    d = jieba.dt
    d.FREQ = Words('jieba', int)
    d.total, d.initialized = d.FREQ[''], True
    whole, d.get_dict_file = d.get_dict_file, lambda: io.BytesIO()
    import jieba.posseg
    d.get_dict_file = whole
    jieba.posseg.dt.word_tag_tab = Words('jieba_tags', str)
    sys.modules['g2p_en.g2p'].cmudict = types.SimpleNamespace(dict=dict)     # text.english replaces it anyway
    load, segment = wordsegment.load, wordsegment.segment         # only needed for unknown compound words
    wordsegment.load = lambda: None
    def later(text):
        if not wordsegment.UNIGRAMS: load()
        return segment(text)
    wordsegment.segment = later


_text = {}

def text_rules():
    """NeoTTS's own rules for numbers, punctuation and pronunciation."""
    if _text: return _text
    # packages that are only imported in passing and cost a lot of memory or time
    for n in ('sklearn', 'scipy', 'pandas', 'matplotlib'): sys.modules.setdefault(n, None)
    for n in ('torch', 'requests', 'transformers', 'transformers.models', 'transformers.models.auto', 'transformers.models.auto.tokenization_auto'):
        if n not in sys.modules: sys.modules[n] = types.ModuleType(n)
    sys.modules.setdefault('typeguard', types.SimpleNamespace(typechecked=lambda f: f))      # rewrites a whole package at every start
    if not hasattr(sys.modules['torch'], 'cuda'): sys.modules['torch'].cuda = types.SimpleNamespace(is_available=lambda: False)
    sys.modules['transformers.models.auto.tokenization_auto'].AutoTokenizer = Tokens
    import opencc
    folder, make = os.path.dirname(opencc.__file__) + '/clib/share/opencc', opencc.OpenCC.__init__
    def near(self, config='t2s'):                                 # opencc cannot open a file in a folder with a Chinese name: stand in that folder and ask for the bare name
        d = os.getcwd()
        os.chdir(folder)
        try: make(self, config if config.endswith('.json') else config + '.json')
        finally: os.chdir(d)
    opencc.OpenCC.__init__ = near
    here, load = os.getcwd(), pickle.load
    os.chdir(ROOT)                                                # its files are looked up from there
    try:
        onnxruntime.InferenceSession = lambda path, **k: network(DATA + '/g2pw.onnx' if str(path).endswith('g2pW.onnx') else path, 2)
        onnxruntime.preload_dlls = lambda *a, **k: None
        light_dictionaries()
        english = {'engdict_cache.pickle': 'english', 'namedict_cache.pickle': 'names'}
        def kept(f, *a, **k):
            n = os.path.basename(str(getattr(f, 'name', '')))
            return Words(english[n], lambda v: [v.split(' ')]) if n in english else load(f, *a, **k)
        pickle.load = kept
        from text.cleaner import clean_text
        from GPT_SoVITS.text import cleaned_text_to_sequence
        import text.chinese2, text.english
        if not text.chinese2.is_g2pw: raise RuntimeError('pronunciation model missing')
        _text.update(clean=clean_text, ids=cleaned_text_to_sequence)
    finally:
        onnxruntime.InferenceSession, pickle.load = Session, load
        os.chdir(here)
    return _text


ENGLISH = re.compile(r"[A-Za-z][A-Za-z0-9'’.\-+&]*(?:[ ]+[A-Za-z][A-Za-z0-9'’.\-+&]*)*")      # a number of its own is read in Chinese
ENDS = '，。？！,.?!~:：—…、；;'
CUTS, CLOSERS = ',.;?!、，。？！：…', '”’")）]】>》」』〉〕｝｠'

def pieces(text):
    """One piece per part of the sentence, at least five characters long: what NeoTTS calls cut5."""
    parts, now = [], ''
    for i, c in enumerate(text.strip('\n')):
        now += c
        if c in CUTS and not (c == '.' and text[i - 1:i].isdigit() and text[i + 1:i + 2].isdigit()):
            parts.append(now)
            now = ''
    out = []
    for p in parts + [now]:
        if not p.strip(CUTS): continue
        while out and p[:1] and p[0] in CLOSERS: out[-1], p = out[-1] + p[0], p[1:]      # a bracket belongs to what it closes
        if p.strip(): out.append(p)
    parts, now = [], ''
    for p in out:
        now += p
        if len(now) >= 5: parts.append(now); now = ''
    if now:
        if parts: parts[-1] += now
        else: parts.append(now)
    return parts

def english(text):
    """Without any Chinese in it everything is English, the numbers too."""
    return not re.search(r'[\u3400-\u9fff]', text) and re.search('[A-Za-z]', text) is not None

def turkish(text):
    """True when text contains Turkish-specific letters."""
    import tr_g2p
    return tr_g2p.is_turkish(text)

def sentences(text, longest=110):
    """English is read in whole sentences, short ones together with the next; only what is very long is divided at a comma."""
    out = []
    for p in re.findall(r'.+?(?:[.!?…]+["”’\')]*(?=\s+["“\'(]?[A-Z0-9]|\s*$)|$)', text.replace('\n', ' ')):
        p = p.strip()
        while len(p) > longest:
            at = max(p.rfind(', ', 20, longest), p.rfind('; ', 20, longest), p.rfind(': ', 20, longest))
            if at < 0: at = p.rfind(' ', 20, longest)
            if at < 0: break
            out.append(p[:at + 1].strip())
            p = p[at + 1:].strip()
        if not p: continue
        if out and (len(out[-1]) < 25 or len(p) < 12) and len(out[-1]) + len(p) < longest: out[-1] += ' ' + p
        else: out.append(p)
    return out

def runs(text):
    """Cuts a line into Chinese and English pieces. (NeoTTS guesses the language and loses some commas in traditional Chinese.)"""
    if english(text): return [('en', text)]
    out, at = [], 0
    for m in ENGLISH.finditer(text):
        if m.start() > at: out.append(('zh', text[at:m.start()]))
        out.append(('en', m.group()))
        at = m.end()
    if at < len(text): out.append(('zh', text[at:]))
    return out


def read(text, meaning, force_lang=None):
    """The sounds of a line and what its characters mean."""
    r = text_rules()
    if force_lang == 'tr' or (force_lang is None and turkish(text) and not re.search(r'[\u3400-\u9fff]', text)):
        import tr_g2p
        p = tr_g2p.tr_to_phones(text)
        if not p: return np.array([], 'i8'), np.zeros((0, 1024), 'f4')
        return np.array(r['ids'](p, 'v2'), 'i8'), np.zeros((len(p), 1024), 'f4')
    phones, means = [], []
    for lang, part in runs(text):
        p, per, norm = r['clean'](part, lang, 'v2')
        phones += r['ids'](p, 'v2')
        means.append(np.repeat(meaning(norm), per, 0) if lang == 'zh' else np.zeros((len(p), 1024), 'f4'))
    return np.array(phones, 'i8'), np.concatenate(means)
