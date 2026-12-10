"""Count pronounced word forms in Phonikud's Knesset archive."""
import argparse
from collections import Counter
import json
import re
import subprocess

TOKEN = re.compile(r"[א-ת\u05ab\u05af\u05b0-\u05bd\u05c1\u05c2\u05c7׳|]+")
VOWEL = re.compile(r"[ֱ-ׇֻ]|וּ")
LETTER = re.compile(r"[א-ת]")

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("archive")
    parser.add_argument("output")
    parser.add_argument("--min-count", type=int, default=4)
    args = parser.parse_args()
    counts = Counter()
    with subprocess.Popen(["tar", "-xOf", args.archive], stdout=subprocess.PIPE, text=True, encoding="utf-8") as stream:
        for line in stream.stdout:
            counts.update(word.rsplit("|", 1)[-1] for word in TOKEN.findall(line))
        if stream.wait():
            raise SystemExit("Could not extract the corpus archive")
    frequent = {
        word: count for word, count in counts.items()
        if count >= args.min_count and len(LETTER.findall(word)) >= 2 and VOWEL.search(word)
    }
    with open(args.output, "w", encoding="utf-8") as output:
        json.dump(frequent, output, ensure_ascii=False, sort_keys=True)
    print(f"{sum(counts.values()):,} tokens counted; {len(frequent):,} frequent annotated forms", flush=True)

if __name__ == "__main__":
    main()
