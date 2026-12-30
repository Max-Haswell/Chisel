# Releasing Chisel (this fork)

Every release is produced by GitHub Actions from a **tag**. There is no manual build/upload step.

## How the version is determined

The mod version is taken from the git tag, so the tag name *is* the released version
(`v1` → release `v1`, `@Mod(version = "v1")`, jar `Chisel-<version>.jar`).

Suffixes are meaningful for the release workflow:

| Tag | Result |
|---|---|
| `v1`, `v1.1` | full release, also published to Modrinth/CurseForge if their tokens are configured |
| `v1-snapshot` | marked as GitHub **pre-release**, Modrinth/CurseForge publishing is skipped |
| `v1-pre` | plain release, but Modrinth/CurseForge publishing is skipped |

## Cutting a release

```bash
# 1. all work is committed and pushed to the branch you release from
git push origin HEAD

# 2. tag that exact commit (annotated tags keep the message in the release history)
git tag -a v1 -m "Chisel v1"

# 3. push the tag — this triggers .github/workflows/release-tags.yml
git push origin v1
```

The tag push starts `Release tagged build`, which calls the reusable
[GTNH workflow](https://github.com/GTNewHorizons/GTNH-Actions-Workflows/blob/master/.github/workflows/release-tags.yml)
and does the following:

1. `./gradlew setupCIWorkspace` + `./gradlew assemble` on the CI runner (JDK 8/17/21/25, Gradle build cache);
2. creates (or replaces) the GitHub Release for the tag, with auto-generated notes and `build/libs/*.jar` attached;
3. optionally publishes to the GTNH Maven, Modrinth and CurseForge — each of these steps is skipped silently unless
   the matching repository secrets are present (`MAVEN_USER`/`MAVEN_PASSWORD`, `MODRINTH_TOKEN`,
   `CURSEFORGE_TOKEN`) and the project ids are filled in `gradle.properties`
   (`modrinthProjectId`, `curseForgeProjectId` — currently empty, so only the GitHub Release is produced).

Watch the run:

```bash
gh run list --workflow "Release tagged build"
gh run watch
gh release view v1
```

## Re-releasing the same version

Delete the tag locally and remotely, then tag again — the workflow removes the existing GitHub Release for that tag
before creating it:

```bash
gh release delete v1 --yes
git push origin :refs/tags/v1
git tag -d v1
# ... fix, commit, push ...
git tag -a v1 -m "Chisel v1" && git push origin v1
```

## Custom release notes

The reusable workflow uses `.changelogs/<tag>.md` as the release body when that file exists, otherwise it asks GitHub
to generate notes from the commits since the previous tag. For a hand-written changelog, add
`.changelogs/v1.md` before pushing the tag.
