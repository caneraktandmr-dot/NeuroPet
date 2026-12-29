# -*- coding: utf-8 -*-
"""Turkish text -> GPT-SoVITS v2 ARPAbet phoneme mapper for the original Neuro & Evil voices.

Turkish orthography is almost completely phonemic, so mapping each letter directly to
ARPAbet symbols lets the bundled English/Chinese GPT-SoVITS v2 ONNX models speak Turkish
in their own original female voices (no external TTS engine or male system voice).

Tuned against live Neuro/Evil audio tests:
- ü -> UH (clean rounded vowel without awkward Y-glide distortion)
- ı -> IH (closer to Turkish unrounded high-back vowel than AH)
- ğ -> Y next to front vowels (değil -> deyil), silent lengthening otherwise
- Natural Turkish stress placement (unstressed mi/mı/mu/mü, stress before -yor and -ma/-me)
"""
import re

TR_LOWER_MAP = str.maketrans({
    'İ': 'i',
    'I': 'ı',
    'Ç': 'ç',
    'Ğ': 'ğ',
    'Ö': 'ö',
    'Ş': 'ş',
    'Ü': 'ü',
})

# Turkish vowels -> base ARPAbet vowel symbol
VOWELS = {
    'a': ('AA',),
    'e': ('EH',),
    'ı': ('IH',),
    'i': ('IY',),
    'o': ('OW',),
    'ö': ('ER',),
    'u': ('UW',),
    'ü': ('UH',),
    'â': ('AA',),
    'î': ('IY',),
    'û': ('UH',),
}

FRONT_VOWELS = set('eiöüîû')
# Pure ARPAbet vowels that take stress digits 0/1
STRESS_VOWELS = {'AA', 'EH', 'AH', 'IH', 'IY', 'OW', 'ER', 'UW', 'UH'}

# Turkish consonants -> ARPAbet consonant tuple
CONSONANTS = {
    'b': ('B',),
    'c': ('JH',),
    'ç': ('CH',),
    'd': ('D',),
    'f': ('F',),
    'g': ('G',),
    'ğ': (),            # handled contextually in word_to_phones
    'h': ('HH',),
    'j': ('ZH',),
    'k': ('K',),
    'l': ('L',),
    'm': ('M',),
    'n': ('N',),
    'p': ('P',),
    'r': ('R',),
    's': ('S',),
    'ş': ('SH',),
    't': ('T',),
    'v': ('V',),
    'w': ('W',),
    'x': ('K', 'S'),
    'y': ('Y',),
    'z': ('Z',),
    'q': ('K',),
}

# Unstressed Turkish question clitics
UNSTRESSED_WORDS = {
    'mi', 'mı', 'mu', 'mü',
    'misin', 'mısın', 'musun', 'müsün',
    'misiniz', 'mısınız', 'musunuz', 'müsünüz',
    'miyim', 'mıyım', 'muyum', 'müyüm',
    'miyiz', 'mıyız', 'muyuz', 'müyüz',
    'midir', 'mıdır', 'mudur', 'müdür',
    'de', 'da', 'ki',
}

# Well-known character names & common loanwords pronounced natively in English
NAME_PHONES = {
    'neuro': ('N', 'UW1', 'R', 'OW0'),
    'neurosama': ('N', 'UW1', 'R', 'OW0', 'S', 'AA1', 'M', 'AA0'),
    'evil': ('IY1', 'V', 'AH0', 'L'),
    'eviling': ('IY1', 'V', 'AH0', 'L', 'IH0', 'NG'),
    'evilsama': ('IY1', 'V', 'AH0', 'L', 'S', 'AA1', 'M', 'AA0'),
    'vedal': ('V', 'IY1', 'D', 'AH0', 'L'),
    'tutel': ('T', 'UW1', 'T', 'EH0', 'L'),
    'tuteling': ('T', 'UW1', 'T', 'EH0', 'L', 'IH0', 'NG'),
    'neuron': ('N', 'UH1', 'R', 'AA0', 'N'),
    'chat': ('CH', 'AE1', 'T'),
    'stream': ('S', 'T', 'R', 'IY1', 'M'),
    'cookie': ('K', 'UH1', 'K', 'IY0'),
    'cookies': ('K', 'UH1', 'K', 'IY0', 'Z'),
    'pc': ('P', 'IY1', 'S', 'IY1'),
    'ai': ('EY1', 'AY1'),
    'discord': ('D', 'IH1', 'S', 'K', 'AO0', 'R', 'D'),
    'youtube': ('Y', 'UW1', 'T', 'UW0', 'B'),
    'twitch': ('T', 'W', 'IH1', 'CH'),
}

TR_CHARS_RE = re.compile(r'[çğıİöşüÇĞÖŞÜâîûÂÎÛ]')
PUNCT_MAP = {
    '…': '…',
    '...': '…',
    '—': ',',
    '–': ',',
    ';': ',',
    ':': ',',
    '；': ',',
    '：': ',',
    '、': ',',
    '，': ',',
    '。': '.',
    '！': '!',
    '？': '?',
    '~': ',',
    '～': ',',
}

# ---------------------------------------------------------------- Turkish number reading

ONES = ['', 'bir', 'iki', 'üç', 'dört', 'beş', 'altı', 'yedi', 'sekiz', 'dokuz']
TENS = ['', 'on', 'yirmi', 'otuz', 'kırk', 'elli', 'altmış', 'yetmiş', 'seksen', 'doksan']
GROUPS = ['', 'bin', 'milyon', 'milyar', 'trilyon']


def _under_1000(n):
    parts = []
    h, rem = divmod(n, 100)
    if h == 1:
        parts.append('yüz')
    elif h > 1:
        parts.append(ONES[h] + ' yüz')
    t, o = divmod(rem, 10)
    if t:
        parts.append(TENS[t])
    if o:
        parts.append(ONES[o])
    return ' '.join(parts)


def num_to_tr(n):
    if n == 0:
        return 'sıfır'
    if n < 0:
        return 'eksi ' + num_to_tr(-n)
    parts = []
    idx = 0
    while n > 0 and idx < len(GROUPS):
        n, chunk = divmod(n, 1000)
        if chunk:
            if idx == 1 and chunk == 1:
                parts.append('bin')
            else:
                g = GROUPS[idx]
                w = _under_1000(chunk)
                parts.append((w + ' ' + g).strip())
        idx += 1
    return ' '.join(reversed(parts))


def normalize_tr(text):
    """Expand Turkish times, percentages, decimals and integers into words."""
    if not text:
        return ''
    s = text.replace('…', '...').replace('’', "'").replace('`', "'")

    def _time(m):
        h, mi = int(m.group(1)), int(m.group(2))
        if mi == 0:
            return num_to_tr(h)
        if mi < 10:
            return num_to_tr(h) + ' sıfır ' + num_to_tr(mi)
        return num_to_tr(h) + ' ' + num_to_tr(mi)

    s = re.sub(r'(?<!\d)([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?!\d)', _time, s)
    s = re.sub(r'%\s*(\d+)', lambda m: 'yüzde ' + num_to_tr(int(m.group(1))), s)
    s = re.sub(r'(\d+)\s*%', lambda m: 'yüzde ' + num_to_tr(int(m.group(1))), s)
    s = re.sub(r'(\d+)\s*°\s*[Cc]?', lambda m: num_to_tr(int(m.group(1))) + ' derece', s)
    s = re.sub(r'(\d+)[.,](\d+)', lambda m: num_to_tr(int(m.group(1))) + ' virgül ' + ' '.join(num_to_tr(int(d)) for d in m.group(2)), s)
    s = re.sub(r'\d{1,3}(?:\.\d{3})+(?!\d)', lambda m: num_to_tr(int(m.group(0).replace('.', ''))), s)
    s = re.sub(r'\d+', lambda m: num_to_tr(int(m.group(0))), s)
    # Strip apostrophes inside Turkish suffixes like "Neuro'ya" -> "Neuroya"
    s = re.sub(r"(?<=[A-Za-zçğıİöşüÇĞÖŞÜ])'(?=[A-Za-zçğıİöşüÇĞÖŞÜ])", '', s)
    return s


def is_turkish(text):
    """True when text contains Turkish-specific letters."""
    return bool(text and TR_CHARS_RE.search(text))


def _stress_index(w, vowel_indices):
    """Pick the natural Turkish stressed vowel index inside word w."""
    if not vowel_indices:
        return -1
    if w in UNSTRESSED_WORDS:
        return -1
    n_v = len(vowel_indices)
    if n_v == 1:
        return vowel_indices[0]
    # Progressive -yor: stress falls on the syllable immediately before "yor"
    pos_yor = w.rfind('yor')
    if pos_yor > 0:
        before = [vi for vi in vowel_indices if vi < pos_yor]
        if before:
            return before[-1]
    # Common negative imperative/aorist endings: stress pulls one syllable earlier
    for suf in ('miyorum', 'mıyorum', 'muyorum', 'müyorum', 'ma', 'me', 'maz', 'mez'):
        if w.endswith(suf) and len(w) > len(suf) + 1:
            cutoff = len(w) - len(suf)
            before = [vi for vi in vowel_indices if vi < cutoff]
            if before:
                return before[-1]
    # Default Turkish word-final stress
    return vowel_indices[-1]


def word_to_phones(word):
    """Convert a single Turkish word into GPT-SoVITS v2 ARPAbet phonemes."""
    w = word.translate(TR_LOWER_MAP).lower()
    w = re.sub(r'[^a-zçğıöşüâîû]', '', w)
    if not w:
        return []
    if w in NAME_PHONES:
        return list(NAME_PHONES[w])

    vowel_indices = [i for i, ch in enumerate(w) if ch in VOWELS]
    stressed = _stress_index(w, vowel_indices)
    out = []
    for i, ch in enumerate(w):
        if ch in VOWELS:
            stress = '1' if i == stressed else '0'
            for sym in VOWELS[ch]:
                out.append(sym + stress if sym in STRESS_VOWELS else sym)
        elif ch == 'ğ':
            # Front-vowel soft g (değil, eğer, diğer, öğren) sounds like a light Y glide
            prev_c = w[i - 1] if i > 0 else ''
            next_c = w[i + 1] if i + 1 < len(w) else ''
            if (prev_c in FRONT_VOWELS or next_c in FRONT_VOWELS) and (not out or out[-1] != 'Y'):
                out.append('Y')
            # Back-vowel soft g (doğru, yağmur, ağaç) acts as silent lengthening
        elif ch in CONSONANTS:
            for sym in CONSONANTS[ch]:
                if out and out[-1] == sym:
                    continue
                out.append(sym)
    return out


def tr_to_phones(text):
    """Convert a Turkish sentence into a flat list of valid GPT-SoVITS v2 symbols."""
    norm = normalize_tr(text)
    tokens = re.findall(r"[A-Za-zçğıİöşüÇĞÖŞÜâîûÂÎÛ]+|[.!?,;:…—–~]+", norm)
    phones = []
    for tok in tokens:
        if tok[0].isalpha():
            p = word_to_phones(tok)
            if p:
                phones.extend(p)
        else:
            mapped = PUNCT_MAP.get(tok, '')
            if not mapped:
                if '?' in tok:
                    mapped = '?'
                elif '!' in tok:
                    mapped = '!'
                elif '.' in tok:
                    mapped = '.'
                elif ',' in tok:
                    mapped = ','
            if mapped and (not phones or phones[-1] not in ('!', '?', ',', '.', '…')):
                phones.append(mapped)
    return phones
