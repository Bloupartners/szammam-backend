#!/usr/bin/env python3
"""DEV-SETUP automation (qa_plan.md). Offline by default; --env lists env-dependent checks as run-required.
Writes .factory/artifacts/automation_result.json; exit 1 on any failure. Run from anywhere."""
import hashlib, json, os, pathlib, re, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
os.chdir(ROOT)
ENV = "--env" in sys.argv
MVN = [str(ROOT / ("mvnw.cmd" if os.name == "nt" else "mvnw")), "-q", "-B"]
res = {"passed": 0, "failed": 0, "skipped_env": 0, "manual": 0, "failures": []}


def sh(*a):
    return subprocess.run(list(a), capture_output=True, text=True, cwd=ROOT)


def fmt(goal):
    return subprocess.run(MVN + ["spring-javaformat:" + goal], capture_output=True, text=True, cwd=ROOT, timeout=600)


def txt(p):
    return (ROOT / p).read_text(encoding="utf-8")


def section(md, title):
    m = re.search(r"^## " + re.escape(title) + r"\n(.*?)(?=^## |\Z)", md, re.M | re.S)
    return m.group(1) if m else ""


def check(tc, fn):
    try:
        ok, detail = fn()
    except Exception as e:  # a crashing check is a failure, not a crash
        ok, detail = False, f"{type(e).__name__}: {e}"
    if ok:
        res["passed"] += 1
    else:
        res["failed"] += 1
        res["failures"].append({"tc": tc, "detail": str(detail)[:300]})


def ignored(paths):
    r = sh("git", "check-ignore", *paths)
    return [l for l in r.stdout.splitlines() if l.strip()], r.returncode


def tc11():
    o, _ = ignored([".env", "target/", ".idea", "szammam-backend.iml", ".mvn/wrapper/maven-wrapper.jar", ".factory/logs/"])
    return len(o) == 6, o


def tc12():
    return sh("git", "check-ignore", "pom.xml", "README.md", "src/main/java").returncode == 1, "over-ignores"


def tc13():
    o, _ = ignored([".factory/state/x.json", ".factory/bundle.md", ".factory/junit.xml", "scripts/__pycache__/"])
    a, _ = ignored([".factory/artifacts/qa_plan.md"])
    return len(o) == 4 and not a, {"ignored": o, "artifact_ignored": a}


def tc21():
    made = []
    try:
        for p in [".env", "target/x", ".idea/x", "szammam-backend.iml"]:
            f = ROOT / p
            if not f.exists():
                f.parent.mkdir(exist_ok=True)
                f.write_text("")
                made.append(f)
        st = sh("git", "status", "--porcelain", "--untracked-files=all").stdout
        bad = [l for l in st.splitlines() if re.search(r"(\.env$|target/|\.idea/|\.iml$)", l)]
        return not bad, bad
    finally:
        for f in made:
            f.unlink()


def tc22():
    o = sh("git", "ls-files", ".env", "target", ".idea", "*.iml").stdout.strip()
    return not o, o


def tc31():
    head = sh("git", "show", "HEAD:README.md").stdout
    cur = set(txt("README.md").splitlines())
    miss = [h for h in head.splitlines() if h.startswith("## ") and h not in cur]
    return not miss, miss


def tc32():
    return (ROOT / "docs/AI_FACTORY.md").exists() and "docs/AI_FACTORY.md" in txt("README.md"), "missing doc or link"


def tc41():
    n = txt("src/main/resources/application-dev.yml").splitlines().count("    password: ${DB_PASSWORD:app-local}")
    return n == 1, n


def tc42():
    hits = [str(p) for t in ("src", "README.md", "compose.yaml") for p in ([ROOT / t] if (ROOT / t).is_file() else (ROOT / t).rglob("*"))
            if p.is_file() and "szammamapp" in p.read_text(encoding="utf-8", errors="ignore")]
    return not hits, hits


def tc51():
    s = section(txt("README.md"), "Prerequisites")
    miss = [t for t in ["25", "Docker", "Compose", "Git", "../szammam-db", "SZAMMAM_DB_DIR", "mvnw.cmd", "Maven is not required"] if t not in s]
    return not miss, miss


def tc61():
    s = section(txt("README.md"), "Run locally (profile `dev`)")
    i = [s.find(t) for t in ["cp .env.example .env", "docker compose up -d", "docker compose run --rm flyway migrate"]]
    return -1 not in i and i == sorted(i), i


def tc62():
    s = section(txt("README.md"), "Run locally (profile `dev`)")
    return "SZAMMAM_APP_PASSWORD" in s and "DB_PASSWORD" in s, "tokens"


def tc82():
    r = fmt("validate")
    return r.returncode == 0, (r.stdout + r.stderr)[-300:]


def mutate(kind):
    f = next((ROOT / "src/main/java").rglob("SzammamBackendApplication.java"))
    orig = f.read_bytes()
    try:
        s = orig.decode("utf-8")
        if kind == "tab":
            m = re.search(r"^\t", s, re.M)
            s = s[:m.start()] + "    " + s[m.end():]
        elif kind == "trail":
            s = s.replace("{\n", "{ \n", 1) if "{\n" in s else s.replace("{\r\n", "{ \r\n", 1)
        else:  # import order: swap first two imports
            L = s.splitlines(keepends=True)
            ix = [i for i, l in enumerate(L) if l.startswith("import ")]
            L[ix[0]], L[ix[-1]] = L[ix[-1]], L[ix[0]]
            s = "".join(L)
        f.write_bytes(s.encode("utf-8"))
        if kind == "imports":  # import order is enforced by Checkstyle in the validate phase
            r = subprocess.run(MVN + ["validate"], capture_output=True, text=True, cwd=ROOT, timeout=600)
        else:
            r = fmt("validate")
        return r.returncode != 0 and f.name in (r.stdout + r.stderr), f"rc={r.returncode}"
    finally:
        f.write_bytes(orig)


def tc101():
    f = next((ROOT / "src/main/java").rglob("SzammamBackendApplication.java"))
    orig = f.read_bytes()
    try:
        f.write_bytes(orig.decode("utf-8").replace("\t", "    ", 1).encode("utf-8"))
        a = fmt("apply")
        v = fmt("validate")
        return a.returncode == 0 and v.returncode == 0 and f.read_bytes() == orig, f"apply={a.returncode} validate={v.returncode}"
    finally:
        f.write_bytes(orig)


def tc102():
    def h():
        return hashlib.sha256(b"".join(p.read_bytes() for p in sorted((ROOT / "src").rglob("*.java")))).hexdigest()
    if fmt("validate").returncode != 0:
        return False, "validate failed, apply idempotence not testable"
    b = h()
    fmt("apply")
    return h() == b, "apply changed already-valid sources"


def tc111():
    s = section(txt("README.md"), "Code style")
    miss = [t for t in ["spring-javaformat", "spring-javaformat:validate", "spring-javaformat:apply", ".editorconfig"] if t not in s]
    return not miss, miss


def tc121():
    e = txt(".editorconfig")
    j = re.search(r"^\[[^\]]*java[^\]]*\]\n((?:.+\n?)*)", e, re.M)
    ok = all(t in e for t in ["root = true", "charset = utf-8", "insert_final_newline = true"]) and j and "indent_style = tab" in j.group(1)
    return bool(ok), "editorconfig keys"


def tc122():
    e = txt(".editorconfig")
    star = re.search(r"^\[\*\]\n((?:.+\n?)*)", e, re.M).group(1)
    ga = txt(".gitattributes") if (ROOT / ".gitattributes").exists() else ""
    ok = "end_of_line" not in star and re.search(r"\[mvnw\]\s*end_of_line = lf", e) and re.search(r"\[\*\.cmd\]\s*end_of_line = crlf", e) \
        and re.search(r"mvnw\s.*eol=lf", ga) and re.search(r"\*\.cmd\s.*eol=crlf", ga)
    return bool(ok), "eol rules vs .gitattributes"


def tc131():
    c = sh("git", "log", "--all", "--format=%H", "--grep=^style: apply spring-javaformat").stdout.split()
    if not c:
        return False, "style commit not found"
    d = sh("git", "diff", "--name-only", c[0] + "~1", c[0], "--", ".", ":(exclude)src").stdout.split()
    bad = [x for x in d if x not in ("pom.xml", ".editorconfig", "README.md")]
    return not bad, bad


for tc, fn in [("TC-1.1", tc11), ("TC-1.2", tc12), ("TC-1.3", tc13), ("TC-2.1", tc21), ("TC-2.2", tc22), ("TC-3.1", tc31),
               ("TC-3.2", tc32), ("TC-4.1", tc41), ("TC-4.2", tc42), ("TC-5.1", tc51), ("TC-6.1", tc61), ("TC-6.2", tc62),
               ("TC-11.1", tc111), ("TC-12.1", tc121), ("TC-12.2", tc122), ("TC-13.1", tc131), ("TC-8.2", tc82),
               ("TC-9.1", lambda: mutate("tab")), ("TC-9.2a", lambda: mutate("trail")), ("TC-9.2b", lambda: mutate("imports")),
               ("TC-10.1", tc101), ("TC-10.2", tc102)]:
    check(tc, fn)

# Not run here: env-dependent (7.1-7.3, 8.1, 9.3, 13.3) need Docker + szammam-db; manual: 8.3 POSIX, wording of 5.1/6.2, 13.2 diff skim.
res["skipped_env"] = 6
res["manual"] = 4
out = ROOT / ".factory/artifacts/automation_result.json"
out.write_text(json.dumps(res, indent=1))
print(json.dumps({k: v for k, v in res.items() if k != "failures"}), [f["tc"] for f in res["failures"]])
sys.exit(1 if res["failed"] else 0)
