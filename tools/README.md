# Building the offline lexicon

The APK ships the generated SQLite database compressed with gzip. The app expands it once into its private storage and opens it read-only. A content hash names the local database, so a new APK can replace it safely. The original seed lexicon stays editable, and Android builds use the bundled database without fetching any lexical data.

Rebuilding requires Python 3.9+, a tar implementation with 7-Zip support (macOS bsdtar works), JDK 17+ and the project's Android SDK. Put the four upstream files in a directory outside the project, using the file names below. Their revisions and hashes identify the snapshots used for the bundled database.

| Local name | Source | SHA-256 |
| --- | --- | --- |
| wiktionary-hebrew.jsonl | [Kaikki Hebrew extraction](https://kaikki.org/dictionary/Hebrew/kaikki.org-dictionary-Hebrew.jsonl) (Wiktionary dump 2026-10-01) | `c1c6abf161b8a7ff96922a95bb4ba098373b1e4217cad29b0ca9f002d9394204` |
| heb_voc | [UniMorph Hebrew vocalized forms](https://raw.githubusercontent.com/unimorph/heb/b2bff12338caa1922e6aeea128c617730f93d334/heb_voc) | `063e0e3624812d815bacc7b29f0fa6d299c3ee4dd509001c9702b345e813d1bd` |
| heb | [UniMorph Hebrew full spelling](https://raw.githubusercontent.com/unimorph/heb/b2bff12338caa1922e6aeea128c617730f93d334/heb) | `d671647f0a4fb55c97d27ebe9ebe3321c956d8560afb0f08ef95174beb97174d` |
| knesset.7z | [Phonikud Knesset Nikud V6](https://huggingface.co/datasets/thewh1teagle/phonikud-data/resolve/ec9e861cac567737c880111ebc6897f36ae292a0/knesset_nikud_v6.txt.7z) | `7002aaee131ca54d2a715131304b7e92adbf99ae6e9af10fed7bd8358429e141` |

Run from the project root. The corpus counter defaults to a minimum of four occurrences per annotated form.

```sh
python3 tools/count_corpus.py /path/to/sources/knesset.7z /path/to/sources/knesset-counts.json
python3 tools/build_lexicon.py /path/to/sources
./gradlew :app:assembleDebug
```

The builder uses the same Kotlin pronunciation and pattern code as the Android app. It stores linguistic analyses with known metadata and deduplicates equivalent spellings in search results. Commonness comes from observed forms in the parliamentary corpus. Such forms help coverage, and their diacritization and stress are automatic. The search uses available Wiktionary topics and categories for semantic filtering. Root-slot filters use identified roots only where their positions can be determined unambiguously. Without sourced stress, the engine uses its Hebrew pronunciation rules and a final-stress default.

For attribution and license terms, see [lexicon-attribution.txt](../app/src/main/assets/lexicon-attribution.txt).
