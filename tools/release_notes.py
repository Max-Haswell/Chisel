#!/usr/bin/env python3
"""Generate a release body for this repository in the house style.

The style (same as the Biomes O' Plenty releases of this fork):

    ## Внесённые изменения
    | # | Описание изменений | Коммит |
    | 1 | **Что изменено.** Подробности, причина, следствие | [abc1234](commit link) |

    ## Установка
    1..3

    * * *

    Полный список коммитов: [v1...v2](compare link)

The script only builds a *draft*: commit subjects and bodies are used as the row text, so the
wording is expected to be edited by hand before the tag is pushed. Releases are published by the
`Release tagged build` workflow, which uses `.changelogs/<tag>.md` as the release body when that
file exists, so the usual flow is:

    python3 tools/release_notes.py --tag v3 > .changelogs/v3.md
    $EDITOR .changelogs/v3.md        # polish the wording
    git add .changelogs/v3.md && git commit -m "docs: add release notes for v3"
    git tag -a v3 -m "Chisel v3" && git push origin v3
"""

import argparse
import os
import re
import subprocess
import sys

JAR_PREFIX = "chisel"

INSTALL_TEMPLATE = """## Установка

1. Скачайте `{jar}` (раздел Assets ниже).
2. Поместите его в папку `mods/` профиля Minecraft 1.7.10 (Forge 10.13.4.1614 или новее, Java 8).
3. Убедитесь, что в `mods/` лежит только один файл мода: `-api`, `-dev`, `-dev-preshadow` и `-sources` — это \
вспомогательные артефакты для разработки, а не для игры.
"""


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
                # continuation of the previous bullet
                bullets[-1] = (bullets[-1] + " " + stripped).strip()
        commits.append((sha, subject.strip(), bullets))
    return commits


def filter_commits(commits):
    """Drop commits that only touch changelogs/docs, they are not user facing."""
    keep = []
    for sha, subject, bullets in commits:
        if subject.lower().startswith(("docs:", "chore: release notes")):
            continue
        keep.append((sha, subject, bullets))
    return keep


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


def main():
    parser = argparse.ArgumentParser(description="Generate a release body in the project house style.")
    parser.add_argument("--tag", help="tag being released (default: the latest tag)")
    parser.add_argument("--previous", help="previous tag (default: derived from the tag)")
    parser.add_argument("--repo", help="owner/name (default: parsed from the origin remote)")
    parser.add_argument("--jar-prefix", default=JAR_PREFIX, help="artifact name prefix (default: %(default)s)")
    parser.add_argument("--all", action="store_true", help="keep docs-only commits in the table")
    args = parser.parse_args()

    tag = args.tag or (git("describe", "--tags", "--abbrev=0") if True else None)
    if not tag:
        sys.exit("no tags in this repository, pass --tag")

    previous = args.previous
    if previous is None and tag_exists(tag):
        try:
            previous = git("describe", "--tags", "--abbrev=0", "%s^" % tag)
        except subprocess.CalledProcessError:
            previous = None

    rev_range = "%s..%s" % (previous, tag) if previous else tag
    commits = read_commits(rev_range)
    if not args.all:
        commits = filter_commits(commits)

    repo = args.repo or detect_repo()

    out = ["## Внесённые изменения", "", "| # | Описание изменений | Коммит |", "| --- | --- | --- |"]
    rows = build_rows(commits, repo)
    out.extend(rows or ["| 1 | Только изменения сборки и документации | - |"])
    out.append("")
    out.append(INSTALL_TEMPLATE.format(jar="%s-%s.jar" % (args.jar_prefix, tag)))
    if previous:
        out.append("* * *")
        out.append("")
        out.append(
            "Полный список коммитов: [%s...%s](https://github.com/%s/compare/%s...%s)"
            % (previous, tag, repo, previous, tag)
        )

    sys.stdout.write("\n".join(out).rstrip() + "\n")


if __name__ == "__main__":
    os.chdir(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    main()
