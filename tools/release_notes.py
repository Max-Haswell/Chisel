#!/usr/bin/env python3
"""Generate and validate release bodies for this repository.

Rendering rules (fixed, the same for every release - see RELEASING.md):

    ### Внесённые изменения

    | # | Описание изменений | Коммит |
    | --- | --- | --- |
    | 1 | **Короткий заголовок.** Что было не так и что сделано | [abc1234](https://github.com/OWNER/REPO/commit/abc1234) |

    ---

    ### Установка

    1. Скачайте `chisel-vN.jar` (раздел Assets ниже).
    2. Поместите его в папку `mods/` профиля Minecraft 1.7.10 (Forge 10.13.4.1614 или новее, Java 8).
    3. Убедитесь, что в `mods/` лежит только один файл мода: `-api`, `-dev`, `-dev-preshadow` и `-sources` — это
       вспомогательные артефакты для разработки, а не для игры.

    * * *

    Полный список коммитов: [v1...v2](https://github.com/OWNER/REPO/compare/v1...v2)

Usage:

    python3 tools/release_notes.py --tag v3 > .changelogs/v3.md   # draft
    $EDITOR .changelogs/v3.md                                      # polish the wording
    python3 tools/release_notes.py --check .changelogs/v3.md --tag v3
    git tag -a v3 -m "Chisel v3" && git push origin v3
    gh release edit v3 --title "Chisel - v3"

The `Release tagged build` workflow uses `.changelogs/<tag>.md` as the release body, so the file has
to be committed before the tag is pushed.
"""

import argparse
import os
import re
import subprocess
import sys

JAR_PREFIX = "Chisel"

CHANGES_TITLE = "### Внесённые изменения"
INSTALL_TITLE = "### Установка"
TABLE_HEADER = "| # | Описание изменений | Коммит |"
TABLE_SEPARATOR = "| --- | --- | --- |"
RULE = "---"
FOOTER_PREFIX = "Полный список коммитов:"

INSTALL_STEPS = [
    "1. Скачайте `{jar}` (раздел Assets ниже).",
    "2. Поместите его в папку `mods/` профиля Minecraft 1.7.10 (Forge 10.13.4.1614 или новее, Java 8).",
    "3. Убедитесь, что в `mods/` лежит только один файл мода: `-api`, `-dev`, `-dev-preshadow` и `-sources` — "
    "это вспомогательные\n   артефакты для разработки, а не для игры.",
]

ROW_RE = re.compile(r"^\| (\d+) \| .+ \| \[(\w+)\]\(https://github\.com/[\w.-]+/[\w.-]+/commit/(\w+)\) \|$")
FOOTER_RE = re.compile(r"^Полный список коммитов: \[([^\]]+)\]\(https://github\.com/[\w.-]+/[\w.-]+/compare/[\w.-]+\)$")


def git(*args):
    return subprocess.check_output(["git"] + list(args), stderr=subprocess.DEVNULL).decode("utf-8", "replace").strip()


def tag_exists(tag):
    try:
        git("rev-parse", "--verify", "--quiet", "refs/tags/%s" % tag)
        return True
    except subprocess.CalledProcessError:
        return False


def detect_repo():
    url = git("remote", "get-url", "origin")
    match = re.search(r"github\.com[:/]([^/]+/[^/.]+)", url)
    return match.group(1) if match else "OWNER/REPO"


def read_commits(rev_range):
    """Return a list of (hash, subject, [bullets]) in chronological order.

    Commit bodies are wrapped by hand, so a bullet continues on the following indented lines.
    """
    raw = git("log", "--reverse", "--format=%H%x00%s%x00%b%x01", rev_range)
    commits = []
    for chunk in raw.split("\x01"):
        chunk = chunk.strip("\n")
        if not chunk:
            continue
        sha, subject, body = chunk.split("\x00")
        bullets = []
        for line in body.splitlines():
            stripped = line.strip()
            if not stripped:
                continue
            if stripped.startswith(("- ", "* ")):
                bullets.append(stripped[2:].strip())
            elif line[:1].isspace() and bullets:
                bullets[-1] = (bullets[-1] + " " + stripped).strip()
        commits.append((sha, subject.strip(), bullets))
    return commits


def filter_commits(commits):
    """Drop commits that only touch changelogs/docs, they are not user facing."""
    return [c for c in commits if not c[1].lower().startswith(("docs:", "chore: release notes"))]


def cell(text):
    # A pipe would break the markdown table, and newlines are not allowed inside a row
    return re.sub(r"\s+", " ", text).replace("|", "\\|").strip()


def emphasize(text):
    """Bold the leading clause so a row reads like ``**Thing.** what changed about it``."""
    text = text.strip().rstrip(".") + "."
    for sep in (":", ". "):
        head, found, tail = text.partition(sep)
        if found and tail.strip() and len(head) <= 80:
            return "**%s.** %s" % (head.rstrip("."), tail.strip())
    return "**%s**" % text.rstrip(".")


def build_rows(commits, repo):
    """One row per logical change: per bullet when the commit has them, otherwise per commit."""
    rows = []
    index = 0
    for sha, subject, bullets in commits:
        link = "[%s](https://github.com/%s/commit/%s)" % (sha[:7], repo, sha)
        for entry in (bullets or [subject]):
            index += 1
            rows.append("| %d | %s | %s |" % (index, cell(emphasize(entry)), link))
    return rows


def render(tag, previous, repo, rows, jar_prefix):
    out = [CHANGES_TITLE, "", TABLE_HEADER, TABLE_SEPARATOR]
    out.extend(rows or ["| 1 | Только изменения сборки и документации | - |"])
    out.extend(["", RULE, "", INSTALL_TITLE, ""])
    out.append("\n".join(INSTALL_STEPS).format(jar="%s-%s.jar" % (jar_prefix, tag)))
    if previous:
        out.extend(["", "* * *", ""])
        out.append(
            "%s [%s...%s](https://github.com/%s/compare/%s...%s)" % (FOOTER_PREFIX, previous, tag, repo, previous, tag)
        )
    return "\n".join(out).rstrip() + "\n"


def check(path, tag, jar_prefix):
    """Validate a changelog against the rendering rules. Returns a list of problems."""
    with open(path, encoding="utf-8") as handle:
        lines = [line.rstrip() for line in handle.read().replace("\r\n", "\n").split("\n")]

    while lines and not lines[0].strip():
        lines.pop(0)

    problems = []
    if not lines or lines[0] != CHANGES_TITLE:
        problems.append("первая строка должна быть %r" % CHANGES_TITLE)
        return problems

    try:
        table_start = lines.index(TABLE_HEADER)
    except ValueError:
        return problems + ["нет строки заголовка таблицы %r" % TABLE_HEADER]

    if lines[table_start + 1] != TABLE_SEPARATOR:
        problems.append("после заголовка таблицы должна идти строка %r" % TABLE_SEPARATOR)

    index = table_start + 2
    expected = 1
    while index < len(lines) and lines[index].startswith("|"):
        match = ROW_RE.match(lines[index])
        if not match:
            problems.append("строка %d таблицы не по формату '| N | текст | [хеш](ссылка на коммит) |'" % expected)
        else:
            if int(match.group(1)) != expected:
                problems.append("строка %d таблицы пронумерована как %s" % (expected, match.group(1)))
            if not match.group(2) == match.group(3)[:7]:
                problems.append("строка %d: подпись ссылки не совпадает с хешем коммита" % expected)
        expected += 1
        index += 1

    if expected == 1:
        problems.append("таблица изменений пуста")

    while index < len(lines) and not lines[index].strip():
        index += 1

    if index >= len(lines) or lines[index] != RULE:
        problems.append("после таблицы должен идти разделитель %r" % RULE)
    else:
        index += 1

    while index < len(lines) and not lines[index].strip():
        index += 1

    if index >= len(lines) or lines[index] != INSTALL_TITLE:
        problems.append("после разделителя должен идти заголовок %r" % INSTALL_TITLE)
        return problems

    body = "\n".join(lines[index:])
    for step in INSTALL_STEPS:
        marker = step.split("`")[0] if "`" in step else step
        if marker not in body:
            problems.append("в разделе установки нет пункта %r" % marker.strip())

    jar = "%s-%s.jar" % (jar_prefix, tag) if tag else None
    # Case insensitive: releases before the archive base name was capitalized used "chisel-vN.jar"
    if jar and jar.lower() not in body.lower():
        problems.append("в разделе установки не упомянут артефакт %r" % jar)

    footers = [line for line in lines[index:] if line.startswith(FOOTER_PREFIX)]
    for footer in footers:
        if not FOOTER_RE.match(footer):
            problems.append("футер не по формату: %r" % footer)

    return problems


def main():
    parser = argparse.ArgumentParser(description="Generate or validate a release body (see RELEASING.md).")
    parser.add_argument("--tag", help="tag being released (default: the latest tag)")
    parser.add_argument("--previous", help="previous tag (default: derived from the tag)")
    parser.add_argument("--repo", help="owner/name (default: parsed from the origin remote)")
    parser.add_argument("--jar-prefix", default=JAR_PREFIX, help="artifact name prefix (default: %(default)s)")
    parser.add_argument("--all", action="store_true", help="keep docs-only commits in the table")
    parser.add_argument("--check", metavar="FILE", help="validate an existing changelog instead of generating one")
    args = parser.parse_args()

    if args.check:
        if not os.path.isfile(args.check):
            sys.stderr.write(
                "Нет файла описания релиза %s. Он обязателен: см. RELEASING.md, раздел «Правило оформления релизов».\n"
                % args.check
            )
            return 1
        problems = check(args.check, args.tag, args.jar_prefix)
        if problems:
            sys.stderr.write("Формат описания релиза нарушен (%s):\n" % args.check)
            for problem in problems:
                sys.stderr.write("  - %s\n" % problem)
            return 1
        print("Формат в порядке: %s" % args.check)
        return 0

    tag = args.tag or git("describe", "--tags", "--abbrev=0")

    previous = args.previous
    if previous is None and tag_exists(tag):
        try:
            previous = git("describe", "--tags", "--abbrev=0", "%s^" % tag)
        except subprocess.CalledProcessError:
            previous = None

    commits = read_commits("%s..%s" % (previous, tag) if previous else tag)
    if not args.all:
        commits = filter_commits(commits)

    repo = args.repo or detect_repo()
    sys.stdout.write(render(tag, previous, repo, build_rows(commits, repo), args.jar_prefix))
    return 0


if __name__ == "__main__":
    os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    sys.exit(main())
