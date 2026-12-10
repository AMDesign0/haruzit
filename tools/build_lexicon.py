"""Build the bundled, searchable SQLite lexicon from checked source snapshots."""
import argparse
from collections import Counter, defaultdict
import gzip
import hashlib
import json
from pathlib import Path
import re
import shutil
import sqlite3
import subprocess
import tempfile
import unicodedata

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "app/src/main/assets"
DISPLAY_MARKS = "ְֱֲֳִֵֶַָׇֹֺֻּׁׂ"
SOUND_MARKS = DISPLAY_MARKS + "\u05ab\u05af\u05bd"
HEBREW_WORD = re.compile(r"[א-ת][" + DISPLAY_MARKS + r"א-ת׳]*")
VOWEL = re.compile(r"[ֱ-ׇֻ]|וּ")
POS = {"noun": 0, "N": 0, "verb": 1, "V": 1, "adj": 2, "ADJ": 2, "adv": 3, "ADV": 3, "name": 4}
GENERAL_TOPICS = {"sciences", "lifestyle", "human-sciences", "natural-sciences"}
ROOT_CATEGORY = re.compile(r"Hebrew terms belonging to the root ([א-תׁׂ־]+)")


def normalize(word, marks=DISPLAY_MARKS):
    return "".join(
        char for char in unicodedata.normalize("NFD", word.replace("'", "׳"))
        if char in marks or not unicodedata.combining(char)
    )


def plain(word):
    return normalize(word, "")


def pointed(word):
    text = normalize(word)
    return text if HEBREW_WORD.fullmatch(text) and VOWEL.search(text) else None


def marked_stress(romanization):
    if not romanization or any(x in romanization for x in (" ", "→", ",")):
        return None
    if "ˈ" in romanization:
        after = romanization.rsplit("ˈ", 1)[1]
        vowels = re.findall("[aeiouɛɔɑəɐɪʊæ]+", after.lower())
        return max(0, len(vowels) - 1) if vowels else None
    normalized = unicodedata.normalize("NFD", romanization)
    if "\u0301" in normalized:
        return sum(char.lower() in "aeiou" for char in normalized.rsplit("\u0301", 1)[1])
    return None


def morphology(tags):
    tags = set(tags)
    masculine = bool(tags & {"masculine", "MASC"})
    feminine = bool(tags & {"feminine", "FEM"})
    gender = ("m" if masculine else "f") if masculine != feminine else None
    number = next((i for i, labels in [(3, {"dual", "DU"}), (2, {"plural", "PL"}), (1, {"singular", "SG"})]
                   if tags & labels), 0)
    person = next((i for i, label in enumerate(("first-person", "second-person", "third-person"), 1)
                   if tags & {label, str(i)}), None)
    tense = next((i for i, labels in enumerate(({"past", "PST"}, {"present", "PRS"}, {"future", "FUT"},
                                                {"imperative", "IMP"})) if tags & labels), None)
    state = 1 if "construct" in tags else 0 if tags & {"absolute", "indefinite", "definite"} else None
    return gender, number, person, tense, state


class Sources:
    def __init__(self):
        self.words = defaultdict(dict)
        self.topics = set()
        self.frequencies = Counter()
        self.known_spellings = defaultdict(set)
        self.roots = defaultdict(set)

    def add(self, word, spelling, lemma, pos, grammar, priority, stress=None, reading=None):
        if not word:
            return
        stripped = plain(word)
        spelling = spelling if HEBREW_WORD.fullmatch(spelling) else stripped
        record = (spelling, lemma, priority, stress, reading)
        analyses = self.words[word]
        key = (pos, *grammar)
        if key not in analyses or priority < analyses[key][2]:
            analyses[key] = record
        self.known_spellings[stripped].add(pos)

    def seeds(self):
        for line in (ASSETS / "lexicon.tsv").read_text(encoding="utf-8").splitlines():
            if not line or line.startswith("#"):
                continue
            word, pos, gender, number, rank, stress, *spelling = line.split("|")
            self.add(pointed(word), spelling[0] if spelling else plain(word), plain(word),
                     {"n": 0, "v": 1, "a": 2, "d": 3}.get(pos, 5),
                     (gender if gender in ("m", "f") else None, {"s": 1, "p": 2}.get(number, 0), None, None, None),
                     int(rank) - 10, int(stress == "e"))

    def wiktionary(self, source):
        with source.open(encoding="utf-8") as rows:
            for line in rows:
                entry = json.loads(line)
                lemma = plain(entry.get("word", ""))
                if not HEBREW_WORD.fullmatch(lemma):
                    continue
                pos = POS.get(entry.get("pos"), 5)
                sounds = [item["ipa"] for item in entry.get("sounds", [])
                          if "Modern-Israeli" in item.get("tags", []) and "ipa" in item]
                roman = [form["form"] for form in entry.get("forms", []) if "romanization" in form.get("tags", [])]
                stress = next((n for v in sounds + roman if (n := marked_stress(v)) is not None), None)
                senses = entry.get("senses", [])
                topics = {tag for sense in senses for tag in sense.get("topics", [])} - GENERAL_TOPICS
                categories = entry.get("categories", []) + [tag for sense in senses for tag in sense.get("categories", [])]
                for group in categories:
                    if not isinstance(group, dict):
                        continue
                    original = group.get("orig", "")
                    if original.startswith("he:"):
                        topics.add(original[3:].lower())
                    root = ROOT_CATEGORY.fullmatch(group.get("name", ""))
                    if root:
                        self.roots[lemma].add(plain(root[1]).replace("־", ""))
                self.topics.update((lemma, topic) for topic in topics)
                for form in entry.get("forms", []):
                    tags = set(form.get("tags", []))
                    if tags & {"class", "error-unrecognized-form", "archaic", "Biblical-Hebrew", "pausal"}:
                        continue
                    word = pointed(form["form"])
                    if not word:
                        continue
                    canonical = "canonical" in tags
                    if canonical and len(senses) == 1:
                        tags.update(senses[0].get("tags", []))
                    spelling = lemma if canonical else next((
                        target.split("#")[0] for _, target in form.get("links", []) if target
                        and HEBREW_WORD.fullmatch(target.split("#")[0]) and target.split("#")[0] == plain(target.split("#")[0])
                    ), plain(word))
                    self.add(word, spelling, lemma, pos, morphology(tags), 0 if canonical else 2,
                             stress if canonical else None)

    def unimorph(self, vocalized, unvocalized):
        spellings = defaultdict(set)
        with unvocalized.open(encoding="utf-8") as rows:
            for line in rows:
                if len(parts := line.strip().split("\t")) != 3:
                    continue
                lemma, spelling, tags = parts
                spellings[(plain(lemma), tags)].add(plain(spelling))
        with vocalized.open(encoding="utf-8") as rows:
            for line in rows:
                if len(parts := line.strip().split("\t")) != 3:
                    continue
                lemma, spelling, tags = parts
                word = pointed(spelling)
                if not word:
                    continue
                base = plain(word)
                lemma = plain(lemma)
                alternatives = spellings.get((lemma, tags), set())
                skeleton = lambda word: word.replace("י", "").replace("ו", "")
                aliases = sorted(candidate for candidate in alternatives if skeleton(candidate) == skeleton(base))
                spelling = base if base in alternatives or len(aliases) != 1 else aliases[0]
                features = tags.split(";")
                self.add(word, spelling, lemma, POS.get(features[0], 5), morphology(features), 1)

    def corpus(self, counts):
        rows = json.loads(counts.read_text(encoding="utf-8"))
        choices = {}
        for raw, count in rows.items():
            word = pointed(raw)
            if not word:
                continue
            base = plain(word)
            self.frequencies[base] += count
            best = choices.get(word)
            if best is None or count > best[0]:
                choices[word] = count, normalize(raw, SOUND_MARKS)
        for word, (count, reading) in choices.items():
            base = plain(word)
            if word not in self.words:
                pos = 4 if self.known_spellings[base] == {4} else 5
                self.add(word, base, base, pos, (None, 0, None, None, None), 4,
                         reading=reading if reading != word else None)
            elif count >= 4 and reading != word:
                analyses = self.words[word]
                for key, (spelling, lemma, priority, stress, _) in list(analyses.items()):
                    analyses[key] = (spelling, lemma, priority, stress, reading)

    def write(self, output):
        known_roots = set().union(*self.roots.values())
        with output.open("w", encoding="utf-8", newline="") as out:
            for word, analyses in sorted(self.words.items()):
                ranked = sorted(analyses.items(), key=lambda pair: (pair[1][2], str(pair[0]), pair[1][0]))
                known_types = {features[0] for features in analyses if features[0] != 5}
                for (pos, gender, number, person, tense, state), (spelling, lemma, priority, stress, reading) in ranked:
                    if pos == 5 and known_types:
                        continue
                    frequency = max(self.frequencies[spelling], self.frequencies[plain(word)])
                    rank = 0 if priority < 0 else 100 if frequency == 0 else 1
                    roots = self.roots[lemma]
                    root = next(iter(roots)) if len(roots) == 1 else ""
                    if not roots and pos == 1 and lemma in known_roots:
                        root = lemma
                    fields = (word, spelling, reading, lemma, pos, gender, number, stress, person, tense, state,
                              rank * 10_000_000 - frequency * 10 + priority, root)
                    out.write("\t".join("" if item is None else str(item) for item in fields) + "\n")


FIELDS = """pointed TEXT NOT NULL, plain TEXT NOT NULL, reading_text TEXT, lemma TEXT,
    pos INTEGER NOT NULL, gender TEXT, number INTEGER NOT NULL, person INTEGER, tense INTEGER,
    construct_state INTEGER, rank INTEGER NOT NULL, syllables INTEGER NOT NULL, stress INTEGER NOT NULL"""
for family in ("phonetic", "spelled"):
    FIELDS += ", " + ", ".join(f"{family}_{key} {kind} NOT NULL" for key, kind in (
        ("loose", "TEXT"), ("full", "TEXT"), ("rich", "TEXT"), ("start", "TEXT"), ("consonants", "INTEGER"),
        ("stressed_loose", "TEXT"), ("stressed_full", "TEXT")))
FIELDS += ", last_consonant TEXT NOT NULL, shape TEXT NOT NULL, template INTEGER NOT NULL, stripped TEXT"


def database(keys, topics, output):
    with sqlite3.connect(output) as db:
        db.executescript(f"""
            PRAGMA journal_mode=OFF;
            PRAGMA synchronous=OFF;
            CREATE TABLE words (id INTEGER PRIMARY KEY, {FIELDS});
            CREATE TABLE suffixes (suffix TEXT PRIMARY KEY, word_id INTEGER NOT NULL) WITHOUT ROWID;
            CREATE TABLE topics (word TEXT, topic TEXT, PRIMARY KEY (word, topic)) WITHOUT ROWID;
            CREATE INDEX topics_by_topic ON topics(topic, word);
        """)
        def rows():
            with keys.open(encoding="utf-8") as stream:
                for line in stream:
                    row = line.rstrip("\n").split("\t")
                    spelling = plain(row[0])
                    row[2] = row[2].replace("\u05ab", "") if row[2] else None
                    if row[2] == row[0]:
                        row[2] = None
                    if row[3] == row[1]:
                        row[3] = None
                    yield (*row[:7], *row[8:], spelling if spelling != row[1] else None)
        placeholders = ",".join("?" * 31)
        db.executemany(f"INSERT INTO words VALUES (NULL,{placeholders})", rows())
        db.executemany("INSERT INTO topics VALUES (?, ?)", sorted(topics))
        suffix_candidates = {}
        for identifier, spelling, stripped in db.execute("SELECT id, plain, coalesce(stripped, plain) FROM words ORDER BY rank, id"):
            for length in range(2, min(5, len(spelling)) + 1):
                if spelling.endswith(stripped[-length:]):
                    suffix_candidates.setdefault(spelling[-length:], identifier)
            for length in range(2, min(5, len(stripped)) + 1):
                suffix_candidates.setdefault(stripped[-length:], identifier)
        db.executemany("INSERT INTO suffixes VALUES (?, ?)", sorted(suffix_candidates.items()))
        for column in ("plain", "stripped", "phonetic_loose", "spelled_loose", "phonetic_start",
                       "spelled_start", "template", "last_consonant"):
            condition = " WHERE stripped IS NOT NULL" if column == "stripped" else ""
            db.execute(f"CREATE INDEX words_by_{column} ON words({column}){condition}")
        db.execute("ANALYZE")
        count, forms, spellings = db.execute("SELECT count(*), count(DISTINCT pointed), count(DISTINCT plain) FROM words").fetchone()
        if db.execute("PRAGMA quick_check").fetchone()[0] != "ok":
            raise RuntimeError("Generated SQLite database failed integrity check")
        print(f"{count:,} grammatical entries; {forms:,} distinct pointed forms; {spellings:,} distinct non-pointed spellings")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("source_dir", type=Path)
    args = parser.parse_args()
    source = args.source_dir
    entries = Sources()
    entries.seeds()
    entries.wiktionary(source / "wiktionary-hebrew.jsonl")
    entries.unimorph(source / "heb_voc", source / "heb")
    entries.corpus(source / "knesset-counts.json")
    build = ROOT / "app/build"
    build.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=build) as temp:
        temp = Path(temp)
        normalized, keys, output = (temp / filename for filename in ("entries.tsv", "keys.tsv", "lexicon.db"))
        entries.write(normalized)
        subprocess.run(
            [str(ROOT / "gradlew"), ":app:generateLexiconKeys", "--console=plain",
             f"-PlexiconInput={normalized}", f"-PlexiconOutput={keys}"],
            cwd=ROOT, check=True
        )
        database(keys, entries.topics, output)
        version = hashlib.sha256(output.read_bytes()).hexdigest()[:16]
        compressed = temp / "lexicon.db.gz"
        with output.open("rb") as data, compressed.open("wb") as target:
            with gzip.GzipFile(filename="", fileobj=target, mode="wb", mtime=0) as archive:
                shutil.copyfileobj(data, archive)
        print(f"SQLite: {output.stat().st_size:,} bytes; compressed asset: {compressed.stat().st_size:,} bytes")
        compressed.replace(ASSETS / "lexicon.db.packed")
        (ASSETS / "lexicon.version").write_text(version + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()
