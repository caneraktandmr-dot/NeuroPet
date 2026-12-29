# -*- coding: utf-8 -*-
"""Turkish text -> GPT-SoVITS v2 ARPAbet phoneme mapper for the original Neuro & Evil voices.

Turkish orthography is almost completely phonemic, so mapping each letter directly to
ARPAbet symbols lets the bundled English/Chinese GPT-SoVITS v2 ONNX models speak Turkish
in their own original female voices (no external TTS engine or male system voice).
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

# Turkish vowels -> (base ARPAbet vowel, ...)
VOWELS = {
    'a': ('AA',),
    'e': ('EH',),
    'ı': ('AH',),
    'i': ('IY',),
    'o': ('OW',),
    'ö': ('ER',),
    'u': ('UW',),
    'ü': ('Y', 'UW'),   # palatalized rounded vowel; natural-sounding approximation in English ARPAbet
    'â': ('AA',),
    'î': ('IY',),
    'û': ('Y', 'UW'),
}

# Turkish consonants -> ARPAbet consonant tuple
CONSONANTS = {
    'b': ('B',),
    'c': ('JH',),
    'ç': ('CH',),
    'd': ('D',),
    'f': ('F',),
    'g': ('G',),
    'ğ': (),            # yumuşak g: silent lengthening in modern Istanbul Turkish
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

# Common Turkish-specific letters that clearly identify Turkish text
TR_CHARS_RE = re.compile(r'[çğıİöşüÇĞÖŞÜâîûÂÎÛ]')
# Allowed punctuation in GPT-SoVITS symbols2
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
    # Times: 14:30 -> on dört otuz, 09:00 -> dokuz
    def _time(m):
        h, mi = int(m.group(1)), int(m.group(2))
        if mi == 0:
            return num_to_tr(h)
        if mi < 10:
            return num_to_tr(h) + ' sıfır ' + num_to_tr(mi)
        return num_to_tr(h) + ' ' + num_to_tr(mi)
    s = re.sub(r'(?<!\d)([01]?\d|2[0-3]):([0-5]\d)(?::[0-5]\d)?(?!\d)', _time, s)
    # Percentages: %50 or 50% -> yüzde elli
    s = re.sub(r'%\s*(\d+)', lambda m: 'yüzde ' + num_to_tr(int(m.group(1))), s)
    s = re.sub(r'(\d+)\s*%', lambda m: 'yüzde ' + num_to_tr(int(m.group(1))), s)
    # Degrees: 25°C / 25°
    s = re.sub(r'(\d+)\s*°\s*[Cc]?', lambda m: num_to_tr(int(m.group(1))) + ' derece', s)
    # Decimals: 3.14 or 3,14
    s = re.sub(r'(\d+)[.,](\d+)', lambda m: num_to_tr(int(m.group(1))) + ' virgül ' + ' '.join(num_to_tr(int(d)) for d in m.group(2)), s)
    # Remaining integers (strip digit grouping dots if any)
    s = re.sub(r'\d{1,3}(?:\.\d{3})+(?!\d)', lambda m: num_to_tr(int(m.group(0).replace('.', ''))), s)
    s = re.sub(r'\d+', lambda m: num_to_tr(int(m.group(0))), s)
    # Strip apostrophes inside Turkish suffixes like "Neuro'ya" -> "Neuroya"
    s = re.sub(r"(?<=[A-Za-zçğıİöşüÇĞÖŞÜ])'(?=[A-Za-zçğıİöşüÇĞÖŞÜ])", '', s)
    return s


def is_turkish(text):
    """True when text contains Turkish-specific letters."""
    return bool(text and TR_CHARS_RE.search(text))


# Well-known character/brand names pronounced natively in English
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
}


def word_to_phones(word):
    """Convert a single Turkish word into GPT-SoVITS v2 ARPAbet phonemes.

    Turkish stress is normally on the final syllable of the word.
    """
    w = word.translate(TR_LOWER_MAP).lower()
    # Clean non-letter characters
    w = re.sub(r'[^a-zçğıöşüâîû]', '', w)
    if not w:
        return []
    if w in NAME_PHONES:
        return list(NAME_PHONES[w])
    vowel_indices = [i for i, ch in enumerate(w) if ch in VOWELS]
    last_v = vowel_indices[-1] if vowel_indices else -1
    out = []
    prev_ch = ''
    for i, ch in enumerate(w):
        if ch in VOWELS:
            seq = VOWELS[ch]
            stress = '1' if i == last_v else '0'
            for sym in seq:
                if sym in ('AA', 'EH', 'AH', 'IY', 'OW', 'ER', 'UW'):
                    out.append(sym + stress)
                else:
                    # Skip extra 'Y' glide after palatal consonants or another 'y'
                    if sym == 'Y' and prev_ch in ('y', 'ç', 'c', 'ş', 'j', 'i', 'e'):
                        continue
                    out.append(sym)
        elif ch in CONSONANTS:
            seq = CONSONANTS[ch]
            for sym in seq:
                # Avoid identical doubled consonant spam from yumuşak g / loanwords
                if out and out[-1] == sym:
                    continue
                out.append(sym)
        prev_ch = ch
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
