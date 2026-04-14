# Release operator runbook

Run every command from the repository root with Java 11 available.

## Required secrets and protected environments

Create and protect these GitHub environments in repository settings before the first release. Required reviewers and any wait rules are configured in GitHub settings, not in workflow YAML.

### `release-live-smoke`

- Required secrets: `SRT_USERNAME`, `SRT_PASSWORD`
- Purpose: approve and run the protected live smoke gate before publish
- Canonical command shape: `SRT_USERNAME=... SRT_PASSWORD=... ./gradlew liveSmokeTest`

### `release-publish`

- Required secrets: `SONATYPE_USERNAME`, `SONATYPE_PASSWORD`, `SIGNING_KEY`, `SIGNING_PASSWORD`
- Optional compatibility override still wired through the workflow: `SONATYPE_STAGING_PROFILE_ID`
- Purpose: approve and run `./gradlew releaseToMavenCentral`
- Workflow-side Gradle property mapping: `SONATYPE_USERNAME` -> `mavenCentralUsername`, `SONATYPE_PASSWORD` -> `mavenCentralPassword`

## Canonical release tag format

Use `vMAJOR.MINOR.PATCH` only.

Valid examples:

- `v1.2.3`
- `v0.9.0`

Invalid examples:

- `1.2.3`
- `v1.2`
- `v1.2.3-rc1`
- `release-1.2.3`

The release workflow listens for `v*.*.*` tag pushes, then `validateReleasePreflight` and the shell preflight both reject anything that does not normalize to `^v[0-9]+\.[0-9]+\.[0-9]+$` and the same non-`SNAPSHOT` Gradle version.

## Offline verification contract

PRs and `main` use the same secret-free gates as the release pre-publish validation job:

```bash
./gradlew clean check publishToMavenLocal :samples:java-smoke:test
./gradlew --project-dir samples/java-smoke test
```

Both commands must pass before tagging a release. The root build command keeps `apiCheck` and the workspace-backed `:samples:java-smoke:test` path in the gate, and the standalone `--project-dir samples/java-smoke` command reruns the same consumer as its own build so it resolves the published coordinates from `mavenLocal()` instead of `project(":")`.

## Release trigger procedure

1. Start from the reviewed commit you want to release and make sure it is reachable from `main`.
2. Run the offline verification commands exactly as shown above.
3. Create the canonical tag on that commit.

   ```bash
   git tag v1.2.3
   git push origin v1.2.3
   ```

4. GitHub Actions starts `.github/workflows/release.yml` for that tag.
5. `pre-publish-validation` checks the exact tag format, verifies the tagged SHA, verifies the SHA is reachable from `origin/main`, runs `./gradlew validateReleasePreflight`, then reruns both offline verification commands on that same SHA.
6. Approve the protected `release-live-smoke` environment when prompted so GitHub can run the live smoke job with `SRT_USERNAME` / `SRT_PASSWORD`.
7. If live smoke passes and the version is not already published, approve the protected `release-publish` environment when prompted so GitHub can run `./gradlew releaseToMavenCentral` with the publish/signing secrets.

## Duplicate-version and rerun behavior

Before any protected job starts, the workflow checks the Maven Central POM URL for the target version.

- If the POM already exists, the workflow marks the release as `already-published`, skips protected live smoke and publish, and continues to post-publish verification.
- If this is not the first workflow attempt for the tag and Maven Central still does not show the target POM, the workflow fails with `rerun-blocked` before publish. Do not use reruns to force a second publish attempt for the same tag/version.

## Post-publish Maven Central verification

The workflow's terminal verification job polls Maven Central for the POM, main jar, sources jar, javadoc jar, and all matching `.asc` signatures. To run the same check manually after publish, set `RELEASE_VERSION` to the published tag version without the leading `v` and run:

```bash
RELEASE_GROUP=io.github.hvho1119 RELEASE_ARTIFACT=srt-kotlin RELEASE_VERSION=1.2.3 MAVEN_CENTRAL_BASE_URL=https://repo1.maven.org/maven2 bash -lc 'group_path="${RELEASE_GROUP//./\/}"; base_url="${MAVEN_CENTRAL_BASE_URL}/${group_path}/${RELEASE_ARTIFACT}/${RELEASE_VERSION}"; required_files=("${RELEASE_ARTIFACT}-${RELEASE_VERSION}.pom" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}.pom.asc" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}.jar" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}.jar.asc" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}-sources.jar" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}-sources.jar.asc" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}-javadoc.jar" "${RELEASE_ARTIFACT}-${RELEASE_VERSION}-javadoc.jar.asc"); for attempt in {1..18}; do missing=0; for filename in "${required_files[@]}"; do artifact_url="${base_url}/${filename}"; if ! curl --silent --show-error --location --fail --output /dev/null "$artifact_url"; then printf "Attempt %s: waiting for %s\n" "$attempt" "$artifact_url"; missing=1; break; fi; done; if [[ "$missing" == "0" ]]; then printf "Verified Maven Central artifacts for %s:%s:%s\n" "$RELEASE_GROUP" "$RELEASE_ARTIFACT" "$RELEASE_VERSION"; exit 0; fi; sleep 20; done; printf "Timed out waiting for Maven Central artifacts for %s:%s:%s.\n" "$RELEASE_GROUP" "$RELEASE_ARTIFACT" "$RELEASE_VERSION" >&2; exit 1'
```

If the version is not published yet, that command will keep waiting and then fail exactly like the workflow. For a deterministic local rehearsal before the first real release exists, run the same command with a known published GAV while keeping the command structure unchanged.
