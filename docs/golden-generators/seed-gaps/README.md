# The seed-gap goldens' generators

These four patches hold the generator-side tests that wrote the nine `*-seed-gaps` goldens
([phase6-kotlin-references, the seed gaps, closed](../../phase6-kotlin-references.md#proof)).
Main's tests read those goldens with `GoldenTape(name)`. The references that answered them exist
only at the third branch's generator commits, so the tests that write them are kept here, as
patches against those commits.

Each patch adds test methods and nothing else. Their inputs are made up: no URLs, and nothing
taken from a device. The goldens they write hold a count, a digest and checkpoints.

| Patch | Generator | Goldens written |
|---|---|---|
| `app-153d569da.diff` | `153d569da` | `app/src/test/resources/golden/`: `settings-codec-seed-gaps.txt`, `backup-seed-gaps.txt`, `settings-defaults-seed-gaps.txt` |
| `lib-e34b159e2.diff` | `e34b159e2` | `app/src/test/resources/golden/`: `extension-seed-gaps.txt`, `utility-seed-gaps.txt` |
| `rust-c9e59485d.diff` | `c9e59485d` | `lib/rust/src/test/resources/golden/`: `clipboard-seed-gaps.txt`, `media-seed-gaps.txt`, `nlp-seed-gaps.txt` |
| `drag-428ce96d1.diff` | `428ce96d1` | `app/src/test/resources/golden/settings-drag-seed-gaps.txt` |

## To write them again

Use a scratch worktree, never the checkout you work in. `$MAIN` is a checkout that has this
directory. The four generators are one chain with no source changes between them, so one worktree
serves all four if it is reset between them.

```sh
git worktree add --detach "$SCRATCH" 153d569da
cd "$SCRATCH"
git apply "$MAIN/docs/golden-generators/seed-gaps/app-153d569da.diff"
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsCodecMatchTest.historiesWithAnUnknownFieldAndEntriesMatch' \
  --tests '*BackupPlanMatchTest.packagesBesideTheVendorPrefixMatch' \
  --tests '*SettingsDefaultsMatchTest.storedTimesKeepJetprefsForm'
```

Then run the same command twice without the variable: each run checks the files the first wrote.
Compare each golden with main's (`cmp`). Before the next generator, undo the patch and drop what
it wrote:

```sh
git checkout -- . && git clean -f -- '*-seed-gaps.txt'
```

Name only the new methods, as above, so no other golden is written again. The other three, each
after `git switch --detach <generator>` and `git apply` of its patch:

```sh
# e34b159e2, lib
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*ExtensionMetadataMatchTest.labelsWithSpaceAroundTheirTextMatch' \
  --tests '*UtilityRulesMatchTest.slashLedPathsAndVersionsDifferingInTheirExtraValue'
# c9e59485d, rust boundary
REFERENCE_GOLDEN=write ./gradlew :lib:rust:testDebugUnitTest --rerun \
  --tests '*ClipboardMatchTest.wildcardsBesideTypesSharingTheirFirstLetters' \
  --tests '*MediaPresentationMatchTest.shortDelaysAndTheEntryAnEvictionTakes' \
  --tests '*NlpMatchTest.everyTextVariationsPolicyMatches'
# 428ce96d1, settingsui's drag
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsDragMatchTest.velocityRulesShowMidContent'
```

Every patch applies cleanly at its generator (`git apply --check`), and all nine goldens came out
of these commands byte for byte the same as main's.
