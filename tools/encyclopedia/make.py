"""Makes app/src/main/resources/wiki_he.gz and wiki_en.gz: the opening sentences of the best known Wikipedia articles.

python3 make.py he <out> <folder with parquet files> [how many]

Source: huggingface.co/datasets/wikimedia/wikipedia (Wikimedia's own copy, November 2023), "20231101.he" and "20231101.simple".
Licence of the texts: CC BY-SA. The credit is shown in the app and said with every answer.
Best known = named in the openings of many other articles, and long. One line for each article: title TAB text, best known first.
"""
import glob, gzip, math, re, sys
from collections import Counter
from concurrent.futures import ProcessPoolExecutor
import pyarrow.parquet as pq

LANG = sys.argv[1]
WORD = re.compile(r"[\w'\"׳״-]+")
IS = {"he": re.compile(r" (הוא|היא|הם|הן|היה|הייתה|היו|הינו|הינה|זהו|זוהי) |[,–-] "), "en": re.compile(r" (is|are|was|were|means|refers) ")}[LANG]
# Pages about pages, dates and lists, and what a family assistant should not explain by itself.
SKIP = {"he": r"^(רשימת|תבנית|פורטל|קטגוריה|שמות|\d+( לפנה.ס)?$|\d+ ב|עונת |אירועים|דף )|האם התכוונתם|פירושונים",
        "en": r"^(Deaths in |List of|Lists of|Template|Category|\d+( BC)?$|\d+s( BC)?$|(January|February|March|April|May|June|July|August|September|October|November|December) \d+$)|may refer to|can mean|might mean|disambiguation"}[LANG]
ADULT = {"he": r"פורנוגרפ|אונס|התאבד|מין אוראלי|מין אנאלי|אוננות|זנות|פדופיל|איבר ה?מין|תנוחת מין|נקרופיל|סקס",
         "en": r"porn|\brap(e|ed|es|ist|ists)\b|suicid|oral sex|anal sex|masturbat|prostitut|pedophil|penis|vagina|sex position|necrophil|sexual intercourse"}[LANG]
SKIP, ADULT = re.compile(SKIP), re.compile(ADULT, re.I)


def plain(title): return re.sub(r"\s*\([^)]*\)$", "", title).strip()


def opening(text):
    first = next((p.strip() for p in text.split("\n") if len(p.strip()) > 40), "")
    for _ in range(3): first = re.sub(r"\s*[(\[][^()\[\]]*[)\]]", "", first)  # Other spellings, years and pronunciation.
    first = re.sub(r"\s+([,.;:])", r"\1", re.sub(r"\s+", " ", first)).strip()
    first = re.sub(r"[\u0591-\u05bd\u05bf-\u05c7]", "", first)  # Vowel marks, which nobody types.
    out = ""
    for sentence in re.split(r"(?<=[^\s.׳'\"״A-Z][^\s.׳'\"״][.!])\s+(?=[\wא-ת\"״])", first):
        if out and (len(out) + len(sentence) > 280 or sentence[-1] not in ".!"): break
        out = (out + " " + sentence).strip()
        if len(out) > 150: break
    return out if 30 <= len(out) <= 420 and out[-1] in ".!" and not out[0].islower() and not re.match(r"(הוא|היא|היה|הייתה|is|was|are) ", out) else ""


def read(job):
    path, group = job
    table = pq.ParquetFile(path).read_row_group(group, columns=["title", "text"]).to_pydict()
    articles, named = [], Counter()
    for title, text in zip(table["title"], table["text"]):
        words = WORD.findall(text[:2500]); seen = set()
        for n in (1, 2, 3): seen.update(" ".join(words[i:i + n]) for i in range(len(words) - n + 1))
        named.update(w for w in seen if w in TITLES)
        said = opening(text)
        if said and not SKIP.search(title) and not SKIP.search(said) and not ADULT.search(title + " " + said) and IS.search(said): articles.append((title, len(text), said))
    return articles, named


def titles(paths):
    return {plain(t) for p in paths for t in pq.read_table(p, columns=["title"])["title"].to_pylist()}


if __name__ == "__main__":
    out, paths, most = sys.argv[2], sorted(glob.glob(sys.argv[3] + "/*.parquet")), int(sys.argv[4]) if len(sys.argv) > 4 else 30000
    TITLES = titles(paths)
    jobs = [(p, g) for p in paths for g in range(pq.ParquetFile(p).num_row_groups)]
    articles, named = [], Counter()
    with ProcessPoolExecutor(3) as pool:  # Forked, so TITLES is there.
        for some, names in pool.map(read, jobs): articles += some; named.update(names)
    def known(a): return math.log(1 + named[plain(a[0])]) * (0.5 if plain(a[0]) != a[0] else 1) + 1.2 * math.log(a[1])
    articles.sort(key=known, reverse=True)
    with gzip.GzipFile(out, "wb", 9, mtime=0) as f:
        for title, _, said in articles[:most]: f.write(f"{title}\t{said}\n".encode())
    print(len(TITLES), "titles,", len(articles), "usable, kept", min(most, len(articles)))
