# Phase 6: the Kotlin references become golden files

2026-11-23. This is the second half of
[phase 6](all-rust.md#6-retire-the-references-m-done). The owner decided that the frozen
`Reference*.kt` test copies become fixed test data, and then are deleted
([decision](decisions.md#everything-moves-to-rust-2026-11-21)). The C++ half was done first
([record](phase6-oracle-goldens.md)); this page follows its method.

Each `Reference*.kt` is a frozen copy of Kotlin that has since moved to Rust (or of a Compose screen
Rust now draws), and a differential test holds the Rust's answers to the copy's. For each copy the
choice is:

1. **Retire it.** Record the copy's answers to the test's seeded questions as a golden file, have
   the test check the Rust's answers against that file every run, prove with the mutation scripts
   that the file catches what the copy caught, then delete the copy.
2. **Keep it, with a reason**, recorded in the table below.

## The inventory

Taken at `0500aa74f`, before anything was deleted: 166 files, 15,850 counted lines (non-blank,
non-comment, as `scripts/jvm-ledger.py` counts them; 21,648 lines in all). "Frozen at" is the
commit that made the file a test copy; the commit in "Copy of", where there is one, is the source
it was copied from. "Tests that use it" leaves out other `Reference*.kt` files; `AT:` is an
instrumented (device) test. Every copy mirrors code that is now Rust: where a production Kotlin
class of the same name is left, it is a thin adapter over the Rust.

The verdict column is the plan at `0500aa74f`, changed twice on 2026-11-23. First, another branch
took the render path off Compose, Snygg's palette with it, so its references are kept "in flight,
the Compose-free render path". Then the second branch kept three more that the render path or
the test drivers stand on, the lead kept three Snygg copies with the palette's two, and two small
codecs moved to the app family that uses them. On 2026-12-04, with the render path on main, the
fifth branch retired the five Snygg copies kept for it, and their rows say so. The sixth retired
the last 16, and their rows say so too. The inventory counted only `.kt` files; it counts `.java`
too now, which adds `ReferenceCaps.java` (below) and makes it 167. It counted files, so it missed
six copies declared inside a test file; the seventh branch found them by their declarations and
retired them, and they are the next six rows, which makes it 173. Nor did it count copies written as
functions, or as rules worked out inline in a test; the eighth branch found 17, retired 16 and kept
one, and they are the table's last 17 rows, which makes it 190.
[What happened](#what-happened) says, family by family, which were retired and which were left.

* **Unused (7 files).** No test reads them: nothing compares against them. They are deleted
  without goldens, since there is nothing to record.
* **Render (8 files): kept, in flight, the Compose-free render path.** Another branch was taking
  the render path off Compose (icons, Compose types, the Material You palette maths, theme fonts),
  and owned `app/src/test/.../render`. It landed in `f2904bea0`, and the sixth branch retired all
  8 ([what happened](#what-happened)).
* **The render references build on 5 more:** `ReferenceLayoutAssembly`, `ReferencePopupSet`,
  `ReferencePopupGrid`, `ReferenceSwipeGesture` and `ReferenceGlideTypingGesture`. They went
  with the render references, in the sixth branch.
* **Device comparisons (19 files): kept.** The 11 under `app/src/androidTest` (the unused
  `ReferenceSpeaker` aside) and the 8 in `app/src/test` directories that `app/build.gradle.kts`
  compiles into the instrumented tests too (`suggest/a1`, `gif/shared`, `lib/ext/replay`). They
  compare on a device (`DictationInstrumentation`, `TtsInstrumentation`, `A1Instrumentation`,
  `RendererFixtureTest`, `ExtensionDeviceReplay`). Golden files for them would need a device run,
  and this work had no device. The fourth branch wrote them on an emulator and retired all 19
  ([what happened](#what-happened)).
* **Snygg's palette (2 files): kept, in flight, the Compose-free render path.**
  `ReferenceSnyggTheme` resolves dynamic colours through Material 3's colour schemes, and
  `ReferenceSnyggAppearanceValue` holds the colour values named by `ColorPalette`. The palette
  code they guard is that branch's. Once it landed, the fifth branch retired both
  ([what happened](#what-happened)).
* **After that branch** ([phase3-compose-free-path](phase3-compose-free-path.md)): it kept the
  8 render and 2 palette references green without changing them, and added one more,
  `aw/render/ReferenceSnyggPalette.kt` (18 lines): main's `snyggPalette`, verbatim, which
  `PaletteMatchTest` holds Rust's palette to. Their hold ends with that branch; each can then be
  retired the same way as the rest. `ReferenceSnyggPalette` is the one `Reference*` file left: it
  makes main's palette through production's `materialYouScheme`, so materialkolor itself is what
  Rust is held to ([kept, and why](#kept-and-why)).
* **The rest (125 files): retire.**
* **One `.java` file, not in the 166:** `fb/ime/editor/ReferenceCaps.java`, Android's
  `TextUtils.getCapsMode` as AOSP has it. Counting `.java` files, the inventory is 167; the
  table lists it.
* **Six copies declared inside test files, not in the 167:** `ReferenceSystemQueue` in app's
  `SystemProgressMatchTest`, and in lib/rust's tests `ReferenceChromeSizing`,
  `ReferenceSegmentation`, `ReferenceOneHanded`, `ReferencePanelScroll` and
  `ReferenceSubtypePanel`. Counting them, the inventory is 173. The seventh branch retired all six
  ([its verdicts](#the-seventh-branchs-verdicts)).
* **Seventeen frozen functions and inline rules, not in the 173.** Seven are functions named
  `reference*`: app's `referenceHoldDelay`, and in lib/rust's tests `referenceTarget`,
  `referenceEditing`, `referenceCells`, `referenceChoices`, `referencePhoneLabel` and
  `referenceSelection`. androidTest's `referenceIconPath` is the eighth. Seven more are functions
  named plain `reference`: in lib/rust's clipboard dialog, menu, grid and touch tests, its
  dictation preview and extract row tests, and app's `SettingsThemesMatchTest`. The last two are
  rules worked out inline in a test's loop, in lib/rust's `PanelPresentationMatchTest` and
  `SubtypeMatchTest`. Counting them, the inventory is 190. The eighth branch retired 16 and kept
  `referenceIconPath` ([its verdicts](#the-eighth-branchs-verdicts)).

| Family | File | Lines | Copy of | Frozen at | Tests that use it | Verdict |
|---|---|---:|---|---|---|---|
| dictation | `AT:aw/dictation/ReferenceAudioHistory.kt` | 18 | AudioHistory (the listener's recent audio) | `9a269ccb2` | AudioHistoryTest | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferenceDictationSession.kt` | 270 | DictationSession before its state moved to Rust | `9a269ccb2` | AT:LiveSessionComparison, DictationSessionMatchTest | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferenceMicKey.kt` | 29 | the mic key's tap and hold (Kotlin adapter over Rust's) | `9a269ccb2` | MicKeyComparison, MicKeyMatchTest, MicKeyTest | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferenceModelHolder.kt` | 24 | ModelHolder (load once, remember a failed load) | `9a269ccb2` | none | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferencePhraseListener.kt` | 77 | PhraseListener (VAD phrase cutting) | `9a269ccb2` | AT:DictationInstrumentation | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferencePhrases.kt` | 11 | Phrases (adapter over Rust's phrase joining) | `9a269ccb2` | DictationRulesMatchTest, PhrasesTest, SpokenTest | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferenceSpoken.kt` | 19 | Spoken (adapter over Rust's command parsing) | `9a269ccb2` | DictationRulesMatchTest, SpokenTest | Keep: device comparison (androidTest) |
| dictation | `AT:aw/dictation/ReferenceTranscriber.kt` | 39 | Transcriber (Parakeet through sherpa-onnx) | `9a269ccb2` | AT:DictationInstrumentation | Keep: device comparison (androidTest) |
| dictation | `aw/dictation/ReferenceAudioHistory.kt` | 18 | AudioHistory (the listener's recent audio) | `9a269ccb2` | AudioHistoryTest | Retire |
| dictation | `aw/dictation/ReferenceDictation.kt` | 98 | Spoken.kt, Phrases.kt, DictationUndo.kt (2b55078b) | `30eef4b80` | DictationRulesMatchTest | Retire |
| dictation | `aw/dictation/ReferenceDictationSession.kt` | 270 | DictationSession before its state moved to Rust | `9a269ccb2` | AT:LiveSessionComparison, DictationSessionMatchTest | Retire |
| dictation | `aw/dictation/ReferenceMic.kt` | 74 | MicRecorder, MicAudio.Replay.pcm16, Mic.bufferBytes (b1cf45f18) | `8d7ee540c` | MicTraceTest | Retire |
| dictation | `aw/dictation/ReferenceMicKey.kt` | 24 | the Kotlin MicKey (04c48f72c) | `04c48f72c` | MicKeyComparison, MicKeyMatchTest | Retire |
| dictation | `aw/dictation/ReferenceMicKeyAdapter.kt` | 29 | the mic key's tap and hold (Kotlin adapter over Rust's) | `9a269ccb2` | MicKeyComparison, MicKeyMatchTest, MicKeyTest | Retire |
| dictation | `aw/dictation/ReferenceModelCheck.kt` | 39 | ModelCheck (b1cf45f18) | `8d7ee540c` | ModelCheckTraceTest | Retire |
| dictation | `aw/dictation/ReferenceModelHolder.kt` | 24 | ModelHolder (load once, remember a failed load) | `9a269ccb2` | none | Retire |
| dictation | `aw/dictation/ReferencePhrases.kt` | 11 | Phrases (adapter over Rust's phrase joining) | `9a269ccb2` | DictationRulesMatchTest, PhrasesTest, SpokenTest | Retire |
| dictation | `aw/dictation/ReferenceSpoken.kt` | 19 | Spoken (adapter over Rust's command parsing) | `9a269ccb2` | DictationRulesMatchTest, SpokenTest | Retire |
| reader | `AT:aw/reader/ReferenceReader.kt` | 149 | PageText, TextBlock.isShown, FollowAlong.fits, SpeakerKey | `8817f82df` | AT:BoundaryReplay, ReaderComparison, ReaderRulesMatchTest, TtsChunkMatchTest | Keep: device comparison (androidTest) |
| reader | `AT:aw/reader/ReferenceReleasedOnce.kt` | 17 | ReleasedOnce (use/close guard) | `a4e630fd6` | ReleasedOnceTest | Keep: device comparison (androidTest) |
| reader | `AT:aw/reader/ReferenceSpeaker.kt` | 69 | Speaker (the phone's own TTS) | `a4e630fd6` | none | Retire: unused, no test reads it |
| reader | `AT:aw/reader/ReferenceVoiceEngine.kt` | 88 | VoiceEngine (Pocket TTS through sherpa-onnx) | `a4e630fd6` | AT:TtsInstrumentation | Keep: device comparison (androidTest) |
| reader | `aw/reader/ReferenceFollowAlongFacade.kt` | 4 | FollowAlong.fits (adapter over Rust's) | `65fc5b346` | FollowAlongTest, KeyboardToastTextTest, ReaderComparison, ReaderRulesMatchTest, ReaderRulesTest, TextKeyboardComparison, TextKeyboardMatchTest | Retire |
| reader | `aw/reader/ReferenceLoadedVoice.kt` | 57 | LoadedVoice (b1cf45f18) | `8633cc255` | LoadedVoiceTraceTest | Retire |
| reader | `aw/reader/ReferencePlayQueue.kt` | 44 | PlayQueue (the neural voice's timeline) | `a4e630fd6` | PlaybackQueueMatchTest | Retire |
| reader | `aw/reader/ReferenceReader.kt` | 149 | PageText, TextBlock.isShown, FollowAlong.fits, SpeakerKey (66706ff4) | `8a68277d9` | AT:BoundaryReplay, ReaderComparison, ReaderRulesMatchTest, TtsChunkMatchTest | Retire |
| reader | `aw/reader/ReferenceReading.kt` | 142 | ReadAloudService's reading (b1cf45f18) | `2e5737672` | ReadingTraceTest | Retire |
| reader | `aw/reader/ReferenceReleasedOnce.kt` | 17 | ReleasedOnce (use/close guard) | `a4e630fd6` | ReleasedOnceTest | Retire |
| reader | `aw/reader/ReferenceScreen.kt` | 50 | ScreenRules.kt (6c6821ce) | `4ea75f05c` | ScreenComparison, ScreenRulesMatchTest | Retire |
| reader | `aw/reader/ReferenceScreenRulesFacade.kt` | 26 | ScreenRules' Box (adapter over Rust's) | `65fc5b346` | ScreenComparison, ScreenRulesTest | Retire |
| reader | `aw/reader/ReferenceScreenWalk.kt` | 43 | ScreenWalk.visit/walk (dc7256e5) | `a4e630fd6` | ScreenTraversalMatchTest | Retire |
| gif | `aw/gif/ReferenceGif.kt` | 169 | GifSearch.kt's rules, GifSearchKeys, GifResultCache, GifRecents (68e56337) | `3815d2c1b` | GifComparison, GifRulesMatchTest | Retire |
| gif | `aw/gif/ReferenceGifSearch.kt` | 217 | GifSearch, Giphy's fetch, GifImages, GifSender sequencing (b1cf45f18) | `0a715ae9c` | GifSearchTraceTest | Retire |
| gif | `aw/gif/ReferenceGiphy.kt` | 54 | reading GIPHY's answers and building its URLs (3cbbc5a89) | `3cbbc5a89` | GifComparison, GiphyComparison, GiphyRulesMatchTest | Retire |
| gif | `aw/gif/ReferenceLruCache.kt` | 25 | android.util.LruCache, as GifImages used it | `0a715ae9c` | none | Retire |
| gif | `aw/gif/shared/ReferenceSearchTextFacade.kt` | 11 | SearchText (adapter over Rust's search-field editing) | `65fc5b346` | AT:RendererFixtureTest, GifComparison, SearchTextTest | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/ReferenceBoundaryGlideRanker.kt` | 22 | GlideRanker at the JNI boundary | `8817f82df` | BoundaryGlideMatchTest | Retire |
| suggest | `aw/suggest/ReferenceBoundaryLearner.kt` | 17 | WordLearner at the JNI boundary | `8817f82df` | BoundaryLearnerMatchTest | Retire |
| suggest | `aw/suggest/ReferenceLatin.kt` | 217 | LatinSuggester.kt and WordLearner.kt (f89496da) | `66706ff4c` | BoundaryLearnerMatchTest, LatinComparison, LatinRulesMatchTest, NlpLearningMatchTest | Retire |
| suggest | `aw/suggest/ReferenceNlpSwipeWords.kt` | 26 | NlpSwipeWords (b00f8c561) | `b00f8c561` | none | Retire: unused, no test reads it |
| suggest | `aw/suggest/ReferenceStores.kt` | 246 | LearnedWords, KeptWords, PersonalWords, TypingHistory (dd0543de) | `d09f766cf` | StoreComparison, WordStoresMatchTest | Retire |
| suggest | `aw/suggest/ReferenceSuggest.kt` | 259 | WordCharacters, WordCase, TapTrail, QwertyGeometry, PreviousWords, AutoCorrection(Undo) (d36ff93f) | `dd0543de7` | SuggestComparison, SuggestRulesMatchTest | Retire |
| suggest | `aw/suggest/ReferenceSwipe.kt` | 74 | GlideRanker.kt and SwipeWords.kt (d09f766c) | `f89496dae` | SwipeComparison, SwipeRulesMatchTest | Retire |
| suggest | `aw/suggest/ReferenceSwipeWordsFactory.kt` | 6 | a SwipeWords lookup adapter for the reference tests | `b00f8c561` | SwipeComparison, SwipeWordsTest | Retire |
| suggest | `aw/suggest/a1/ReferenceAutoCorrectionFacade.kt` | 10 | AutoCorrection (adapter over Rust's) | `65fc5b346` | AutoCorrectionTest, LatinComparison, SuggestComparison | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/a1/ReferenceLatinDictionaryEngine.kt` | 114 | LatinDictionaryEngine before the native session (7c06586fa) | `7c06586fa` | A1Replay, A1SessionMatchTest, SplitWordsTest | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/a1/ReferenceLatinSuggester.kt` | 43 | LatinSuggester before the native session (7c06586fa) | `7c06586fa` | A1Replay, LatinComparison, LatinSuggesterTest | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/a1/ReferenceQwertyGeometry.kt` | 20 | QwertyGeometry (adapter over Rust's) | `7c06586fa` | none | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/a1/ReferenceWordCaseFacade.kt` | 17 | WordCase (adapter over Rust's) | `65fc5b346` | SuggestComparison, WordCaseTest | Keep: compiled into androidTest for a device comparison |
| suggest | `aw/suggest/a1/ReferenceWordCharactersFacade.kt` | 5 | WordCharacters (adapter over Rust's) | `65fc5b346` | SuggestComparison, WordCharactersTest | Keep: compiled into androidTest for a device comparison |
| settingsui | `aw/settingsui/ReferenceExtensionEditor.kt` | 36 | the Compose extension editor's decisions (step 10 part 3) | `3a883efc6` | SettingsExtensionEditorMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceExtensionScreens.kt` | 45 | the Compose extension screens' decisions (step 10) | `14eb479f6` | SettingsExtensionEditorMatchTest, SettingsExtensionsMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceGroupOneScreens.kt` | 136 | InputFeedback, Smartbar, Gestures, Clipboard and Media screens (33f903a2) | `ab9084acd` | SettingsGroupOneMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceGroupTwoScreens.kt` | 131 | Typing, Dictionary, PhysicalKeyboard, About and Dictation screens (d752cb96) | `f5f3421cc` | SettingsGroupOneMatchTest, SettingsGroupTwoMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceLicenceScreens.kt` | 65 | ThirdPartyLicensesScreen over AboutLibraries 15.3.0 | `df3f05c95` | SettingsLicencesMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceOtherThemeScreens.kt` | 131 | OtherScreen and ThemeScreen (b0d4a9a4f) | `089e8113d` | SettingsGroupOneMatchTest, SettingsGroupTwoMatchTest, SettingsOtherThemeMatchTest, SettingsThemeEditorColourMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceSettingsDrag.kt` | 78 | Compose 1.12.1 verticalScroll drag and fling | `c2a8f824f` | SettingsDragMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceSettingsScreens.kt` | 41 | KeyboardScreen and HomeScreen (04186d1d) | `d4ac289f0` | SettingsUiMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceSettingsScrollbar.kt` | 9 | lib/compose ScrollableModifiers' scrollbar timing | `50c8bc232` | SettingsScrollbarMatchTest | Retire |
| settingsui | `aw/settingsui/ReferenceThemeEditor.kt` | 52 | ThemeEditorComponents' CustomRuleComparator, ThemeTranslations' PropertyNameMap | `a186ed5cd` | SettingsThemeEditorMatchTest | Retire |
| app | `fb/app/ReferenceColorSerializer.kt` | 9 | the Jetpref colour serializer (586890ba1) | `586890ba1` | SettingsDerivationMatchTest, SettingsOtherThemeMatchTest | Retire |
| app | `fb/app/ReferencePreferenceMigration.kt` | 143 | migrateAppPreference (586890ba1) | `586890ba1` | SettingsMigrationMatchTest | Retire |
| app | `fb/app/ReferencePreferenceModel.kt` | 282 | FlorisPreferenceModel's declarations (586890ba1) | `586890ba1` | none | Retire |
| app | `fb/app/ReferenceQuickActionDefaults.kt` | 32 | the default quick-action arrangement (586890ba1) | `586890ba1` | SettingsCodecMatchTest | Retire |
| app | `fb/app/ReferenceSettingsBounds.kt` | 30 | the Compose sliders' bounds (33b8db50) | `586890ba1` | SettingsDefaultsMatchTest, SettingsGroupOneMatchTest | Retire |
| app | `fb/app/ReferenceSettingsCodecs.kt` | 13 | the Jetpref JSON codecs (586890ba1) | `586890ba1` | SettingsCodecMatchTest, SettingsLanguagesMatchTest, SettingsMigrationMatchTest, SettingsNumericMatchTest, SettingsStoredFileMatchTest, SettingsSubtypeMatchTest | Retire |
| app | `fb/app/ReferenceSettingsModel.kt` | 153 | the preference model's declared entries (586890ba1) | `586890ba1` | SettingsDefaultsMatchTest, SettingsGroupOneMatchTest, SettingsGroupTwoMatchTest, SettingsOtherThemeMatchTest, SettingsStoredFileMatchTest, SettingsUiMatchTest, SettingsUiStoredFileMatchTest, SettingsUiWriteCancellationMatchTest | Retire |
| app | `fb/app/ReferenceSubtype.kt` | 186 | Subtype, SubtypePreset and their maps (586890ba1) | `586890ba1` | SettingsCodecMatchTest | Retire |
| app | `fb/app/ReferenceSubtypeEditorState.kt` | 95 | SubtypeEditorState (586890ba1) | `586890ba1` | SettingsLanguagesMatchTest | Retire |
| app | `fb/app/ReferenceSubtypeFallback.kt` | 73 | the removed-layout fallbacks (586890ba1) | `586890ba1` | SettingsSubtypeMatchTest | Retire |
| app | `fb/app/ReferenceSubtypeManager.kt` | 133 | SubtypeManager's codec and repair (586890ba1) | `586890ba1` | SettingsCodecMatchTest, SubtypeSessionTest | Retire |
| app | `fb/app/settings/advanced/ReferenceBackupPolicy.kt` | 46 | BackupScreen/RestoreScreen and ClipboardManager branches (1d2cbc1f6) | `1d2cbc1f6` | BackupArchiveMatchTest, BackupFilesTest, BackupPlanMatchTest, SettingsBackupFlowTest | Retire |
| editor/input | `fb/ime/editor/ReferenceAbstractEditorInstance.kt` | 290 | AbstractEditorInstance (c07983c8d) | `c07983c8d` | EditorPlanMatchTest | Retire |
| editor/input | `fb/ime/editor/ReferenceCaps.java` | 64 | Android's `TextUtils.getCapsMode` (AOSP) | `c07983c8d` | EditorPlanMatchTest, NativeEditorDriver | Kept: a stand-in for the platform, now `FixtureCaps.java` |
| editor/input | `fb/ime/editor/ReferenceEditorContent.kt` | 34 | EditorContent (c07983c8d) | `c07983c8d` | none | Retire |
| editor/input | `fb/ime/editor/ReferenceEditorFlow.kt` | 118 | EditorInstance's replaced branches (c07983c8d) | `c07983c8d` | EditorFlowMatchTest | Retire |
| editor/input | `fb/ime/editor/ReferenceEditorRange.kt` | 26 | EditorRange (c07983c8d) | `c07983c8d` | EditorBoundaryTest, EditorPlanMatchTest, FakeInputConnection | Gone: production's `EditorRange`, which it matched but for its name, takes its place |
| editor/input | `fb/ime/editor/ReferenceEditorState.kt` | 280 | EditorInstance's state handling (c07983c8d) | `c07983c8d` | none | Retire |
| editor/input | `fb/ime/editor/ReferenceImeOptions.kt` | 41 | ImeOptions (c07983c8d) | `c07983c8d` | EditorPlanMatchTest | Retire |
| editor/input | `fb/ime/editor/ReferenceInputAttributes.kt` | 120 | InputAttributes (c07983c8d) | `c07983c8d` | EditorPlanMatchTest | Retire |
| editor/input | `fb/ime/editor/ReferencePlatform.kt` | 54 | the platform facts both editor sides read | `c07983c8d` | EditorPlanMatchTest, KeyGraphTrace, NativeEditorDriver, NlpMatchTest, SettingsCodecMatchTest | Kept: a stand-in for the platform, now `FixturePlatform` |
| editor/input | `fb/ime/editor/ReferenceSpacing.kt` | 153 | EditorInstance's auto-space and phantom-space rules (f44cef4d9) | `f44cef4d9` | SpacingComparison, SpacingMatchTest | Retire |
| editor/input | `fb/ime/editor/ReferenceSpacingAdapter.kt` | 65 | Spacing (adapter over Rust's) | `c07983c8d` | SpacingComparison, SpacingMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputControl.kt` | 40 | KeyboardManager's control branches (c826ca10e) | `c826ca10e` | InputControlMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputDelete.kt` | 20 | KeyboardEditing's delete branches (c826ca10e) | `c826ca10e` | InputDeleteMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputDispatcher.kt` | 54 | InputEventDispatcher (c826ca10e) | `c826ca10e` | InputDispatchMatchTest, InputFixtureMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputFeedback.kt` | 22 | InputFeedbackController's branches (c826ca10e) | `c826ca10e` | InputPolicyMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputPointer.kt` | 17 | Compose popup, rolling and hold decisions (c826ca10e) | `c826ca10e` | InputPolicyMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceInputVisual.kt` | 34 | ComputingEvaluator's labels and icons (c826ca10e) | `c826ca10e` | InputPolicyMatchTest | Retire |
| editor/input | `fb/ime/input/reference/ReferenceKeyboardKeyEvents.kt` | 177 | KeyboardManager's key routing (c826ca10e) | `c826ca10e` | none | Retire |
| editor/input | `fb/ime/input/reference/ReferenceRoutingManager.kt` | 103 | KeyboardManager's routing state (c826ca10e) | `c826ca10e` | InputDispatchMatchTest | Retire |
| keyboard | `fb/ime/core/ReferenceKeyboardSubtypes.kt` | 95 | SubtypeManager (61f1513fb) | `0a9fbaaf4` | SubtypeMatchTest, SubtypeTrace, SubtypeTraceSides | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/core/ReferenceSubtypeJson.kt` | 3 | the persisted subtype JSON codec | `586890ba1` | SettingsCodecMatchTest, SubtypeSessionTest | Retire, with the app family |
| keyboard | `fb/ime/dictionary/ReferenceUserDictionary.kt` | 121 | UserDictionaryScreen and UserDictionary (f5a6fc180) | `52a7f1fe9` | SettingsWordsMatchTest, SettingsWordsTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceKeyCodes.kt` | 98 | KeyCode and its helpers (82543cee2) | `82543cee2` | KeyModelsMatchTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceKeyMetadata.kt` | 68 | key metadata rules (82543cee2) | `82543cee2` | KeyModelsMatchTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceKeyRules.kt` | 71 | key data rules (82543cee2) | `82543cee2` | KeyModelsMatchTest, KeySelectorsMatchTest, LayoutFixtures, LayoutSnapshot | Retire |
| keyboard | `fb/ime/keyboard/ReferenceKeySelectors.kt` | 82 | the case, width, direction, shift and variation selectors (82543cee2) | `82543cee2` | KeySelectorsMatchTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceKeyboardState.kt` | 106 | KeyboardState (82543cee2) | `82543cee2` | KeyModelsMatchTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceLayoutAssembly.kt` | 92 | LayoutManager's assembly (310e74a02) | `310e74a02` | KeyGraphTrace, LayoutAssemblyMatchTest | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/keyboard/ReferenceShift.kt` | 69 | KeyboardManager's shift handlers (7dca4f587) | `7dca4f587` | ShiftComparison, ShiftMatchTest | Retire |
| keyboard | `fb/ime/keyboard/ReferenceTextKeyboardCache.kt` | 10 | TextKeyboardCache (310e74a02) | `310e74a02` | LayoutAssemblyMatchTest | Retire |
| keyboard | `fb/ime/media/emoji/ReferenceEmoji.kt` | 159 | emoji data and suggestions (b0cc7212f) | `b0cc7212f` | EmojiComparison, EmojiInputs, EmojiMatchTest | Retire |
| keyboard | `fb/ime/popup/ReferencePopupGrid.kt` | 212 | the extended popup's grid (72f16306f) | `72f16306f` | PopupComparison, PopupMatchTest, RendererPopupMatchTest | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/popup/ReferencePopupSet.kt` | 112 | MutablePopupSet (72f16306f) | `72f16306f` | PopupComparison, PopupMatchTest | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/text/composing/ReferenceWithRules.kt` | 20 | the rule-table composer (8dada20bb) | `8dada20bb` | ComposingComparison | Retire |
| keyboard | `fb/ime/text/gestures/ReferenceGlideClassifier.kt` | 389 | StatisticalGlideTypingClassifier (ed5a2fe7d) | `ed5a2fe7d` | SwipeIndexTest | Retire |
| keyboard | `fb/ime/text/gestures/ReferenceGlideTypingGesture.kt` | 121 | GlideTypingGesture.Detector (f1f7a3338) | `f1f7a3338` | GesturesMatchTest, GlideGestureComparison | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/text/gestures/ReferenceGlideTypingManager.kt` | 82 | GlideTypingManager (b00f8c561) | `b00f8c561` | none | Retire: unused, no test reads it |
| keyboard | `fb/ime/text/gestures/ReferenceSwipeGesture.kt` | 151 | SwipeGesture.Detector (f1f7a3338) | `f1f7a3338` | GesturesMatchTest, SwipeGestureComparison | Retire (kept for the render path until it landed) |
| keyboard | `fb/ime/text/keyboard/ReferenceTextKeyboard.kt` | 220 | TextKeyboard's geometry (301df36de) | `301df36de` | LayoutSnapshot, TextKeyboardComparison, TextKeyboardMatchTest | Retire |
| nlp | `fb/ime/nlp/ReferenceClipboardSuggestionProvider.kt` | 94 | ClipboardSuggestionProvider (b00f8c561) | `b00f8c561` | none | Retire: unused, no test reads it |
| nlp | `fb/ime/nlp/ReferenceNlpInlineAutofill.kt` | 74 | NlpInlineAutofill (b00f8c561) | `b00f8c561` | none | Retire: unused, no test reads it |
| nlp | `fb/ime/nlp/ReferenceNlpManager.kt` | 333 | NlpManager (b00f8c561) | `b00f8c561` | NlpMatchTest | Retire |
| nlp | `fb/ime/nlp/ReferenceTypingFanOut.kt` | 174 | main's typing fan-out (phase 3 item 1) | `ae452c49b` | TypingTraceMatchTest, TypingTraceSides | Retire |
| nlp | `fb/ime/nlp/latin/ReferenceLatinLanguageProvider.kt` | 336 | LatinLanguageProvider (b00f8c561) | `b00f8c561` | none | Retire |
| nlp | `fb/ime/smartbar/ReferenceCandidatesRow.kt` | 213 | CandidatesRow (b00f8c561) | `b00f8c561` | none | Retire: unused, no test reads it |
| nlp | `fb/ime/smartbar/quickaction/ReferenceQuickActionJson.kt` | 19 | QuickActionJsonConfig | `586890ba1` | none | Retire, with the app family |
| theme | `fb/ime/theme/ReferenceFlorisImeThemeBaseStyle.kt` | 333 | FlorisImeThemeBaseStyle (89019851f) | `89019851f` | ThemeMatchTest | Retire |
| theme | `fb/ime/theme/ReferenceThemeManager.kt` | 103 | ThemeManager (phase 3 item 3) | `4b48cd624` | ThemeMatchTest, ThemeTrace | Retire |
| lib | `fb/lib/crashutility/ReferenceCrash.kt` | 71 | CrashUtility's handler and report (b1cf45f18) | `7e54619a4` | CrashTraceTest | Retire |
| lib | `fb/lib/ext/ReferenceExtensionPolicy.kt` | 71 | extension import and archive policy (091941512) | `091941512` | ExtensionArchiveMatchTest, ExtensionMetadataMatchTest, SettingsExtensionImportMatchTest | Retire |
| lib | `fb/lib/ext/ReferenceExtensionValidation.kt` | 166 | ExtensionValidation (091941512) | `091941512` | ExtensionMetadataMatchTest | Retire |
| lib | `fb/lib/ext/replay/ReferenceExtensionMaintainer.kt` | 58 | ExtensionMaintainer (091941512) | `091941512` | ExtensionDeviceReplay, ExtensionMaintainerMatchTest | Keep: compiled into androidTest for a device comparison |
| lib | `fb/lib/io/ReferenceZipUtils.kt` | 136 | ZipUtils (1d2cbc1f6) | `091941512` | BackupArchiveMatchTest, BackupFilesTest, ExtensionArchiveMatchTest, SettingsBackupFlowTest | Retire |
| lib | `fb/lib/reference/ReferenceFlorisLocale.kt` | 140 | FlorisLocale (1d2cbc1f6) | `1d2cbc1f6` | A1Replay, AT:SettingsOtherThemeDevice, ComposingComparison, EmojiInputs, GifComparison, GiphyComparison, GlideRankerTest, JavaTextComparison, JavaTextTest, KeySelectorsMatchTest, LatinComparison, LayoutFixtures, LayoutSnapshot, NlpPureMatchTest, RendererAccessibilityMatchTest, SettingsOtherThemeMatchTest, SettingsThemeEditorColourMatchTest, StoreComparison, SuggestComparison, SyntheticLayouts, TypingTrace, UtilityRulesMatchTest | Retire |
| lib | `fb/lib/reference/ReferenceFlorisRef.kt` | 155 | FlorisRef (1d2cbc1f6) | `1d2cbc1f6` | none | Retire: unused, no test reads it |
| lib | `fb/lib/reference/ReferenceUtilityRules.kt` | 27 | utility rules (1d2cbc1f6) | `1d2cbc1f6` | UtilityRulesMatchTest | Retire |
| lib | `fb/lib/reference/ReferenceVersionName.kt` | 69 | VersionName (1d2cbc1f6) | `1d2cbc1f6` | UtilityRulesMatchTest | Retire |
| lib | `lib/kotlin: ReferenceMimeTypeFilter.kt` | 77 | MimeTypeFilter (07c8bef83) | `1d2cbc1f6` | MimePolicyMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceClipboard.kt` | 38 | ? | `07c8bef83` | ClipboardMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceGlideTrail.kt` | 29 | ? | `d7b21e291` | GlideTrailMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceMedia.kt` | 65 | ? | `ea735d32a` | MediaPresentationMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceNlp.kt` | 192 | ? | `9c2b99943` | NlpHarnessMatchTest, NlpMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceNlpComposing.kt` | 7 | ? | `9c2b99943` | NlpPureMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferencePanelRules.kt` | 90 | ? | `b089e7711` | PanelRulesMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceRendererSmartbarTouch.kt` | 44 | ? | `743bdb248` | RendererSmartbarTouchMatchTest | Retire |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ReferenceSmartbar.kt` | 138 | ? | `2acffcd62` | SmartbarMatchTest | Retire |
| snygg | `lib/snygg: ReferenceSnyggAttributes.kt` | 180 | Snygg's SnyggAttributes | `938765749` | SnyggEditorMatchTest, SnyggGrammarMatchTest | Retire |
| snygg | `lib/snygg: ReferenceSnyggPropertyCodec.kt` | 41 | Snygg's SnyggPropertyCodec | `9f917ec17` | SnyggValueCorpusTest | Retire |
| snygg | `lib/snygg: ReferenceSnyggPropertySetEditor.kt` | 333 | Snygg's SnyggPropertySetEditor | `6b09d0ca9` | SnyggEditorMatchTest | Retire (kept for the render path until it landed) |
| snygg | `lib/snygg: ReferenceSnyggRule.kt` | 137 | Snygg's SnyggRule | `938765749` | SnyggEditorMatchTest, SnyggGrammarMatchTest, SnyggMatchSupport | Retire |
| snygg | `lib/snygg: ReferenceSnyggSpec.kt` | 149 | Snygg's SnyggSpec | `6b09d0ca9` | SnyggEditorMatchTest | Retire (kept for the render path until it landed) |
| snygg | `lib/snygg: ReferenceSnyggStylesheet.kt` | 75 | Snygg's SnyggStylesheet | `938765749` | SnyggCompilationMatchTest, SnyggEditorMatchTest, SnyggGrammarMatchTest, SnyggMatchSupport | Retire |
| snygg | `lib/snygg: ReferenceSnyggStylesheetEditor.kt` | 50 | Snygg's SnyggStylesheetEditor | `6b09d0ca9` | SnyggEditorMatchTest | Retire |
| snygg | `lib/snygg: ReferenceSnyggTheme.kt` | 137 | Snygg's SnyggTheme | `6b09d0ca9` | InlineChipMatchTest, RenderThemeMatchTest, SnyggCompilationMatchTest, SnyggThemeTest | Retire (kept for the render path, with the palette, until it landed) |
| snygg | `lib/snygg: ReferenceSnyggValueBridge.kt` | 64 | Snygg's SnyggValueBridge | `9f917ec17` | SnyggCompilationMatchTest, SnyggGrammarMatchTest, SnyggMatchSupport, SnyggValueCorpusTest, SnyggValueEdgesMatchTest, SnyggValueMatchTest | Retire (kept for the render path until it landed) |
| snygg | `lib/snygg: reference/ReferenceSnyggAppearanceValue.kt` | 160 | Snygg's SnyggAppearanceValue | `9f917ec17` | SnyggValueEdgesMatchTest | Retire (kept for the render path, with the palette, until it landed) |
| snygg | `lib/snygg: reference/ReferenceSnyggFontValue.kt` | 90 | Snygg's SnyggFontValue | `9f917ec17` | SnyggValueEdgesMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggIdToValueMap.kt` | 26 | Snygg's SnyggIdToValueMap | `9f917ec17` | SnyggValueMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggPaddingValue.kt` | 78 | Snygg's SnyggPaddingValue | `9f917ec17` | SnyggValueEdgesMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggShapeValue.kt` | 236 | Snygg's SnyggShapeValue | `9f917ec17` | SnyggShapeValueTest, SnyggValueMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggSizeValue.kt` | 69 | Snygg's SnyggSizeValue | `9f917ec17` | SnyggValueMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggTextValue.kt` | 77 | Snygg's SnyggTextValue | `9f917ec17` | SnyggValueMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggUriValue.kt` | 55 | Snygg's SnyggUriValue | `9f917ec17` | SnyggValueEdgesMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggValue.kt` | 75 | Snygg's SnyggValue | `9f917ec17` | none | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggValueEncoder.kt` | 37 | Snygg's SnyggValueEncoder | `9f917ec17` | none | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggValueSpec.kt` | 243 | Snygg's SnyggValueSpec | `9f917ec17` | SnyggValueMatchTest | Retire |
| snygg | `lib/snygg: reference/ReferenceSnyggVarValue.kt` | 27 | Snygg's SnyggVarValue | `9f917ec17` | SnyggValueEdgesMatchTest | Retire |
| render | `aw/render/ReferenceAccessibilityLabels.kt` | 49 | Compose QuickAction display names and LatinIME key descriptions | `7922905bb` | RendererAccessibilityMatchTest | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceKeyGraph.kt` | 287 | main's key evaluator and key graph (phase 3 item 2) | `9ac3d23ea` | KeyGraphTrace, KeyGraphTraceInputs, NativeEditorDriver, SmartbarActionsMatchTest, SubtypeTraceGraphs | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceRendererModels.kt` | 63 | TextKeyboardLayoutController's models (7c0b8183) | `2dddd25d7` | none | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceRendererSwipe.kt` | 225 | TextKeyboardLayoutController's swipe handling (7c0b8183) | `2dddd25d7` | none | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceRendererTouch.kt` | 142 | TextKeyboardLayoutController (7c0b8183) | `2dddd25d7` | RendererTouchMatchTest | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceRendererVelocity.kt` | 50 | Android 16's VelocityTracker LSQ2 | `2dddd25d7` | none | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceSmartbarActions.kt` | 64 | main's smartbar action choices (phase 3 item 1) | `fa8d43c7c` | SmartbarActionsMatchTest | Retire (kept for the render path until it landed) |
| render | `aw/render/ReferenceSubtypeBuildRow.kt` | 31 | RustKeyGraphs.build (61f1513fb) | `0a9fbaaf4` | SubtypeMatchTest, SubtypeTraceSides | Retire (kept for the render path until it landed) |
| reader | `aw/reader/SystemProgressMatchTest.kt`, inline `ReferenceSystemQueue` | 17 | Speaker's live, start and last-sentence decisions | `a4e630fd6` | SystemProgressMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ChromeSizingMatchTest.kt`, inline `ReferenceChromeSizing` | 8 | AppPrefs.fontSizeMultiplier and ProvideKeyboardRowBaseHeight's arithmetic | `3707cdc78` | ChromeSizingMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/DictationSegmentationMatchTest.kt`, inline `ReferenceSegmentation` | 25 | PhraseListener's segmentation arithmetic | `84e81d45d` | DictationSegmentationMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/OneHandedMatchTest.kt`, inline `ReferenceOneHanded` | 11 | FlorisImeUi's one-handed row weights and OneHandedPanel's buttons | `7e7b5981d` | OneHandedMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelScrollMatchTest.kt`, inline `ReferencePanelScroll` | 33 | Compose's AndroidFlingSpline and FlingCalculator | `95ac1f183` | PanelScrollMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/SubtypeMatchTest.kt`, inline `ReferenceSubtypePanel` | 4 | SelectSubtypePanel's rows | `a729f9f46` | SubtypeMatchTest | Retire (missed: declared inside its test; the seventh branch) |
| render | `aw/render/RendererHoldDelayMatchTest.kt`, function `referenceHoldDelay` | 8 | InputEventDispatcher's determineLongPressDelay | `1a74db2fa` | RendererHoldDelayMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ChromeMinimumTargetMatchTest.kt`, function `referenceTarget` | 5 | Compose's minimumInteractiveComponentSize, with the next subtype row's clip | `616133f23` | ChromeMinimumTargetMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelPresentationMatchTest.kt`, function `referenceEditing` | 8 | InputEventDispatcher's and QuickAction.InsertKey's hold, repeat and close policy, before stage 3B6 | `162b7cd56` | PanelPresentationMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelPresentationMatchTest.kt`, function `referenceCells` | 11 | Compose's GridCells.Adaptive, without spacing | `162b7cd56` | PanelPresentationMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelPresentationMatchTest.kt`, function `referenceChoices` | 4 | EmojiSet's base tone and variants | `162b7cd56` | PanelPresentationMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/RenderContentMatchTest.kt`, function `referencePhoneLabel` | 7 | TextKeyButton's isTelPadKey and Compose's BiasAlignment.align | `1a74db2fa` | RenderContentMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelSelectionMatchTest.kt`, function `referenceSelection` | 14 | KeyboardEditing's handleClipboardSelect and handleArrow manual-selection flags | `162b7cd56` | PanelSelectionMatchTest | Retire (missed: a function; the eighth branch) |
| render | `AT:aw/icons/IconGoldenDump.kt`, function `referenceIconPath` | 23 | RendererIcons.kt's iconPath at `29cb06dcd`, on Android's own Path.approximate | `1ceb0a139` | none: it writes crates/icons' golden.tsv | Keep: the icons' golden's write path (the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ClipboardDialogMatchTest.kt`, function `reference` | 9 | the clear dialog's Compose column and trailing button row | `40c5f1172` | ClipboardDialogMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ClipboardMenuMatchTest.kt`, function `reference` | 24 | ClipboardInputLayout's callbacks and state: filters, modal selection and clear | `40c5f1172` | ClipboardMenuMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ClipboardPresentationMatchTest.kt`, function `reference` | 10 | the Compose panel's StaggeredGridCells and shortest lane | `ea735d32a` | ClipboardPresentationMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ClipboardTouchMatchTest.kt`, function `reference` | 15 | Compose's 48dp minimum target, later-sibling occlusion and viewport intersection | `40c5f1172` | ClipboardTouchMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/DictationPreviewMatchTest.kt`, function `reference` | 5 | the preview's one-line StartEllipsis | `da0d7e748` | DictationPreviewMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/ExtractChromeMatchTest.kt`, function `reference` | 5 | the extract SnyggRow: weighted field, 8dp action margins, centred action | `6584f1282` | ExtractChromeMatchTest | Retire (missed: a function; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/PanelPresentationMatchTest.kt`, inline | 3 | QuickActionsOverflowPanel's overflow count and EmojiHistoryPopup's move menu | `95ac1f183` | PanelPresentationMatchTest | Retire (missed: inline in its test; the eighth branch) |
| rust boundary | `lib/rust/src/test/kotlin/aw/rust/SubtypeMatchTest.kt`, inline | 1 | the bottom-aligned sheet Column and the input view's spacer | `ea28069bf` | SubtypeMatchTest | Retire (missed: inline in its test; the eighth branch) |
| settingsui | `aw/settingsui/SettingsThemesMatchTest.kt`, function `reference` | 3 | ThemeManagerScreen's grouping | `10247ba30` | SettingsThemesMatchTest | Retire (missed: a function; the eighth branch) |


## What happened

Eight branches, each stopped at a green point between families. **All 166 are retired**, and with
them what the inventory missed: `ReferenceCaps.java`, the six copies declared inside test files,
and 16 of the 17 frozen functions and inline rules. The 17th, `referenceIconPath`, writes a golden
rather than checking one, and stays. One `Reference*` file is left, and it is not one of the
inventory's: `ReferenceSnyggPalette`, which the render path added ([kept, and why](#kept-and-why)).

* **`all-rust/phase6-kotlin`: dictation, reader and gif.** It retired 30: the 23 `app/src/test`
  copies in dictation (10), reader (9) and gif (4), and the **7 that no test read**
  (`368849831`), one of them under `androidTest`. The 31st file deleted is `ReleasedOnceTest`,
  which tested only its copy.
* **`all-rust/phase6-kotlin-2`: suggest, nlp, editor/input and keyboard.** It retired 38, in nine
  deletion commits: suggest 7, nlp 3, editor/input 16 and keyboard 12. The keyboard went in four
  parts (its pure models, the text keyboard, the glide classifier and the user dictionary),
  each with its own generator, cases and deletion.
* **`all-rust/phase6-kotlin-3`: app, lib, rust boundary and three settings copies.** It retired
  32, in five deletion commits: app 13 (with `SettingsSubtypeMatchTest`'s inline session copy), lib
  8, rust boundary 8, settingsui's drag and scrollbar copies, and its licence screen copy: the three
  of that family with nothing to do with colour, palette, Snygg values or the theme editor. Its 32
  are the inventory's 58 "Retire" verdicts in those families less the 26 below.
* **`all-rust/phase6-device-goldens`: the 19 device comparisons** (owed-checks E54, now closed).
  It retired all 19, in six deletion commits: gif's `ReferenceSearchTextFacade`, lib's
  `ReferenceExtensionMaintainer`, the reader's three under `androidTest` (`ReferenceReader`, which
  the boundary replay compared with, and `ReferenceVoiceEngine` with its `ReferenceReleasedOnce`),
  suggest's six in `a1/`, and dictation's eight under `androidTest`. 18 are deleted;
  `ReferenceLatinSuggester` copied no Kotlin, and stays as `FixtureSuggester`. Five families'
  device goldens were written on emulator-5556, and a1's on the host, the only place its
  reference ran.
* **`all-rust/phase6-render-references`: the 26 held for the render path, and Snygg's 5.** Once
  the Compose-free render path was on main, it retired 31, in three deletion commits: theme 2,
  Snygg 21 (the 16 held and the 5 kept for the palette, whose code is Rust's now) and settingsui 8
  (its other 7 and app's `ReferenceColorSerializer`). Each one's answers are goldens now. Two
  pieces of two of them were never copies of shipped code, and moved instead:
  `ReferenceOtherThemeScreens`' `PickerState` is Jetpref's own picker state, so
  `SettingsThemeEditorColourMatchTest` compares with the real library, and
  `ReferenceThemeEditor`'s `CustomRuleComparator` was one call of production's
  `SnyggStylesheetEditor.compareRules`. None guards Compose code that still ships.
  [The fifth branch's verdicts](#the-fifth-branchs-verdicts) gives each file's.
* **`all-rust/phase6-last-references`: the 16 left.** With the render path on main since
  `f2904bea0`, it retired 14 onto goldens, in eight deletion commits: the accessibility labels 1,
  the Compose touch controller 4 (`ReferenceRendererTouch` with its swipe policy, models and
  velocity tracker), the swipe and glide detectors 2, main's subtypes with the build row 2, the
  smartbar's choices 1, the key graph 1, the layout assembly 1, and the popup grid and set 2. None
  is case 3 ([the sixth branch's verdicts](#the-sixth-branchs-verdicts)). The other two were no
  copies of moved code. `ReferenceEditorRange` was production's `EditorRange` but for its name, so
  the fakes use that (`57c2a6f73`). `ReferencePlatform` stands in for the platform, and is
  `FixturePlatform` now, as `ReferenceCaps.java`, which the inventory missed, is
  `FixtureCaps.java` (`e6828f1c7`), the way `ReferenceLatinSuggester` became `FixtureSuggester`.
* **`all-rust/phase6-stragglers`: the six copies declared inside test files.** The inventory
  counted files, so it missed `ReferenceSystemQueue` in app's `SystemProgressMatchTest` and five
  in lib/rust's tests: `ReferenceChromeSizing`, `ReferenceSegmentation`, `ReferenceOneHanded`,
  `ReferencePanelScroll` and `ReferenceSubtypePanel`. It retired all six onto 9 goldens, in six
  deletion commits, one for each copy. All are case 1
  ([the seventh branch's verdicts](#the-seventh-branchs-verdicts)). A sweep for the declaration,
  not the file name, finds no other `Reference*` class in a test file; it finds eight frozen
  functions, which the eighth branch took up. The branch also dropped `Subtype`'s
  unused `@Serializable` and the smartbar plan's unread `shown::KEY_ICON` column
  ([what moved](#what-moved-and-what-was-found)).
* **`all-rust/phase6-functions`: the frozen functions and inline rules.** The seventh branch's
  eight were functions named `reference*`. A wider sweep, for any function named plain `reference`
  and for tests that work their expected answer out themselves, found nine more. It retired 16
  onto 16 goldens, in 14 deletion commits, and kept `referenceIconPath`. All 16 are case 1
  ([the eighth branch's verdicts](#the-eighth-branchs-verdicts)). It also pinned the dictation
  preview's 160,000-sample cap, which no seeded input reached (`908aa9630`), and dropped the
  smartbar plan's unread `shown::ICON` column (`f7ee3f86b`)
  ([what moved](#what-moved-and-what-was-found)).
* **Kept: one of the inventory, `referenceIconPath`,** which writes the icons' golden
  ([kept, and why](#kept-and-why)). The one `Reference*` file left, `ReferenceSnyggPalette`, came
  with the render path after the inventory: case 2.

### The method, as built

* **`GoldenTape`** (`lib/rust/src/testFixtures`, `074e00b53`) records the answers a differential
  test compared, as the text it compared. It chains them into an FNV-1a 64 digest, with
  checkpoints at each power of two, and checks them against `golden/<name>.txt` on the test
  classpath. A golden file holds the count, the final digest and the checkpoints, never an
  answer, so no fixture text reaches a file or a log. A failure names the first range of answers
  that differs. It is kotlin.test's `AssertionFailedError`, which the mutation scripts count as
  caught. `GoldenTapeTest` checks the digest against one worked out apart, in Python.
* **A generator commit per family.** Each test still asserts Rust == reference, and also records
  the reference's answers on `GoldenTape.ofReference`. The goldens are written there with
  `REFERENCE_GOLDEN=write` and the run checked twice without it. A tape of the code under test
  refuses to write, so a regression cannot be recorded as the reference.
* **A deletion commit per family.** The tests record Rust's answers on `GoldenTape.check`, the
  same text in the same order, and the references go, with any helper they leave unused.
* **`GoldenTape.answer`** (`c39145c5f`) records a value beside the question that gave it, for the
  tests whose answers are not text already. The value's `toString()` must be its content, so a
  data class or a list of them records, and `PopupSet`, which prints no content, is recorded by its
  keys.
* **Proof.** `scripts/phase6-mutations.py` runs a family's faults (`scripts/phase6_mutation_cases/`)
  against the JVM tests that compared with the copies. A case counts as caught only by an
  `AssertionFailedError` in a fresh report, so a mutant that does not compile is never caught,
  and the restored source must pass. The scripts that
  already covered the same code ran beside it. Every script ran at `0500aa74f`, with the case
  modules copied in, and again at the family's deletion commit. The second, third and fifth
  branches ran each at the family's cases commit, where the references still are, and at its
  deletion commit; the sixth at its last cases commit and its head; the eighth at each of its two
  cases commits and at its head. The goldens must catch every case the references caught. Each
  run is a batch that ends well inside the two-hour limit on a background command, so no worktree
  is left with a fault in it.
* **On a device** (`41e522831`). `GoldenTape` keeps its files in a `Store`: `Classpath` is the
  JVM's, and androidTest's `DeviceGoldens` reads the test APK's assets
  (`app/src/androidTest/assets/golden`) and, given `-e referenceGolden write`, has the
  references' tapes write to the app's `files/golden`. `scripts/device-goldens.py` builds a
  family's fixture APKs (the debug build is shrunk, and only a fixture build keeps what a test APK
  calls), installs them with `install-dev.sh` and its `--probe`, runs the instrumentation with
  `am instrument`, and pulls what the tapes wrote or checks them. It asserts the app's stores and
  settings unchanged after every run. `scripts/device-mutations.py` runs each family's device
  cases through the same steps (dictation's are `dictation-mutations.py device`); a case whose
  reference a JVM test compared too must fail that test as well.

### Goldens

There are 293: 215 under `app/src/test/resources/golden`, 52 under `lib/rust`'s, 25 under
`lib/snygg`'s and 1 under `lib/kotlin`'s. They hold 151,722 bytes for 59,481,234 answers, the
largest file 798 bytes. The first branch wrote 40 (22,298 bytes), the second 73 (42,464 bytes),
the third 65 (30,694 bytes), the fifth 57 (27,242 bytes for 3,602,330 answers), the sixth 24
(13,924 bytes for 7,172,036 answers), the seventh 9 (4,416 bytes for 188,358 answers). The
seed-gap branch wrote 9 more at the third branch's generators (3,340 bytes for 2,001 answers;
[proof](#proof)), and the eighth branch 16 (7,288 bytes for 179,964 answers).
The strip-tap fix (`fe49b7f86`) rewrote two of the nlp family's from the Rust after review, 56
bytes longer in all, with the same counts. The zip parent fix rewrote `extension-unzips` and
`backup-unzips` the same way, with the same counts and bytes: the frozen reference failed on an
entry whose parent folder the archive does not list, and the extraction now makes it
([zip-parent-dirs](zip-parent-dirs.md#goldens)). E99's branch wrote `dictation-session-streams`
again at its generator `c8dfa5719`, from the reference, with the same counts and bytes. Its tape
had recorded each dictation problem as its string resource's id, and a new string moved the ids;
the test now tells each problem by its name. `dictation-session-editor-filters` is unchanged.

| Family | Generator | Files | Bytes | Answers | Tests |
|---|---|---:|---:|---:|---|
| dictation | `c8dfa5719` | 9 | 5,191 | 2,007,199 | DictationRulesMatchTest, DictationSessionMatchTest, MicKeyMatchTest, MicTraceTest, ModelCheckTraceTest |
| reader | `0fa825bff` | 20 | 10,405 | 1,204,691 | ReaderRulesMatchTest, ScreenRulesMatchTest, TtsChunkMatchTest, PlaybackQueueMatchTest, ScreenTraversalMatchTest, LoadedVoiceTraceTest, ReadingTraceTest |
| gif | `527ff3242` | 11 | 6,702 | 3,197,785 | GifRulesMatchTest, GiphyRulesMatchTest, GifSearchTraceTest |
| suggest | `a142c4cab` | 22 | 13,427 | 21,944,586 | SuggestRulesMatchTest, LatinRulesMatchTest, WordStoresMatchTest, SwipeRulesMatchTest, BoundaryGlideMatchTest, BoundaryLearnerMatchTest, NlpLearningMatchTest |
| nlp | `e2dc488cf`, `fe49b7f86` | 3 | 2,093 | 1,200,000 | TypingTraceMatchTest |
| input policy | `8f7677bf2` | 6 | 3,352 | 272,587 | InputControlMatchTest, InputDeleteMatchTest, InputPolicyMatchTest |
| editor pair | `448e43677` | 16 | 8,298 | 3,495,571 | EditorPlanMatchTest, EditorFlowMatchTest, EditorBoundaryTest, NlpEditorHandoffMatchTest, SpacingMatchTest, InputDispatchMatchTest, InputFixtureMatchTest |
| keyboard models | `ccf820d33` | 17 | 11,022 | 9,807,325 | ShiftMatchTest, ComposingMatchTest, EmojiMatchTest, KeyModelsMatchTest, KeySelectorsMatchTest, LayoutAssemblyMatchTest |
| text keyboard | `a652f64cc` | 3 | 2,074 | 2,854,694 | TextKeyboardMatchTest, LayoutAssemblyMatchTest's two layout tests |
| glide classifier | `2c76c1088` | 3 | 1,148 | 522 | SwipeIndexTest's three ranking tests |
| user dictionary | `c050132b4` | 3 | 1,106 | 5,021 | SettingsWordsMatchTest, SettingsWordsTest |
| app | `153d569da` | 21 | 9,714 | 227,473 | SettingsMigrationMatchTest, SettingsCodecMatchTest, SettingsNumericMatchTest, SettingsDefaultsMatchTest, SettingsStoredFileMatchTest, SettingsUiStoredFileMatchTest, SettingsSubtypeMatchTest, SettingsLanguagesMatchTest, BackupPlanMatchTest, BackupArchiveMatchTest, BackupFilesTest, SettingsBackupFlowTest |
| lib | `e34b159e2` | 17 | 8,444 | 1,408,575 | UtilityRulesMatchTest, CrashTraceTest, ExtensionMetadataMatchTest, ExtensionArchiveMatchTest, SettingsExtensionImportMatchTest, BackupArchiveMatchTest, BackupFilesTest; lib/kotlin's MimePolicyMatchTest |
| rust boundary | `c9e59485d` | 30 | 13,554 | 710,731 | lib/rust's ClipboardMatchTest, GlideTrailMatchTest, MediaPresentationMatchTest, NlpPureMatchTest, PanelRulesMatchTest, RendererSmartbarTouchMatchTest, SmartbarMatchTest, NlpMatchTest, NlpHarnessMatchTest |
| settingsui: drag, scrollbar | `428ce96d1` | 3 | 1,212 | 800 | SettingsDragMatchTest, SettingsScrollbarMatchTest |
| settingsui: licences | `5876fe9f7` | 3 | 1,110 | 981 | SettingsLicencesMatchTest |
| theme | `9d6864f36` | 5 | 2,504 | 750,067 | ThemeMatchTest |
| snygg | `6378593dd` | 25 | 13,494 | 2,732,134 | lib/snygg's SnyggGrammarMatchTest, SnyggStylesheetMatchTest, SnyggValueMatchTest, SnyggValueEdgesMatchTest, SnyggValueCorpusTest, SnyggCompilationMatchTest, SnyggEditorMatchTest, RenderThemeMatchTest, InlineChipMatchTest |
| settingsui: the screens, theme editor and colour | `fc24ed43b`, `9e73863f8` | 27 | 11,244 | 120,129 | SettingsUiMatchTest, SettingsGroupOneMatchTest, SettingsGroupTwoMatchTest, SettingsOtherThemeMatchTest, SettingsExtensionsMatchTest, SettingsExtensionEditorMatchTest, SettingsThemeEditorMatchTest, SettingsDerivationMatchTest |
| accessibility labels | `1f5e56b3c` | 2 | 946 | 22,720 | RendererAccessibilityMatchTest |
| the Compose touch controller | `a684ad379` | 5 | 2,079 | 45,795 | RendererTouchMatchTest |
| swipe and glide detectors | `de885d9f9` | 3 | 1,744 | 654,171 | GesturesMatchTest |
| subtypes | `9c7b1a891`, `5562d0823` | 3 | 2,025 | 1,034,979 | SubtypeMatchTest |
| smartbar choices | `d543fe259`, `5562d0823` | 1 | 650 | 148,152 | SmartbarActionsMatchTest |
| key graph | `1fb2fdeaa`, `5562d0823` | 3 | 2,196 | 4,266,436 | KeyGraphMatchTest |
| layout assembly | `ab8a579b2` | 2 | 1,260 | 331,328 | LayoutAssemblyMatchTest's two layout tests |
| popup grid and set | `93d44e40e` | 5 | 3,024 | 668,455 | PopupMatchTest, RendererPopupMatchTest |
| the inline copies | `b3b407663` | 9 | 4,416 | 188,358 | SystemProgressMatchTest; lib/rust's ChromeSizingMatchTest, OneHandedMatchTest, DictationSegmentationMatchTest, PanelScrollMatchTest, SubtypeMatchTest |
| the frozen functions | `2b822c1de` | 7 | 3,069 | 94,827 | RendererHoldDelayMatchTest; lib/rust's ChromeMinimumTargetMatchTest, PanelPresentationMatchTest, RenderContentMatchTest, PanelSelectionMatchTest |
| the other frozen rules | `738e37aa6` | 9 | 4,219 | 85,137 | SettingsThemesMatchTest; lib/rust's ClipboardDialogMatchTest, ClipboardMenuMatchTest, ClipboardPresentationMatchTest, ClipboardTouchMatchTest, DictationPreviewMatchTest, ExtractChromeMatchTest, PanelPresentationMatchTest, SubtypeMatchTest |

**To write a family's goldens again**, check out its generator commit, where the references
still are, and run its tests with the variable set. Then run them twice without it, and copy the
files to the branch:

```sh
git switch --detach c8dfa5719     # or 0fa825bff, 527ff3242
export ANDROID_HOME=$(sed -n 's/^sdk.dir=//p' local.properties)
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*DictationRulesMatchTest' --tests '*DictationSessionMatchTest' \
  --tests '*MicKeyMatchTest' --tests '*MicTraceTest' --tests '*ModelCheckTraceTest'
```

Name only the family's tests: any other tape in the same run refuses the variable. The second
branch's commands, each at its generator commit:

```sh
# a142c4cab, suggest
--tests '*SuggestRulesMatchTest' --tests '*LatinRulesMatchTest' --tests '*WordStoresMatchTest' \
  --tests '*SwipeRulesMatchTest' --tests '*BoundaryGlideMatchTest' --tests '*BoundaryLearnerMatchTest' \
  --tests '*NlpLearningMatchTest'
# e2dc488cf, nlp: main's answers, two of which fe49b7f86 replaced (below)
--tests '*TypingTraceMatchTest'
# 8f7677bf2, input policy
--tests '*InputControlMatchTest' --tests '*InputDeleteMatchTest' --tests '*InputPolicyMatchTest'
# 448e43677, editor pair
--tests '*EditorPlanMatchTest' --tests '*EditorFlowMatchTest' --tests '*EditorBoundaryTest' \
  --tests '*NlpEditorHandoffMatchTest' --tests '*SpacingMatchTest' --tests '*InputDispatchMatchTest' \
  --tests '*InputFixtureMatchTest'
# ccf820d33, keyboard models
--tests '*ShiftMatchTest' --tests '*ComposingMatchTest' --tests '*EmojiMatchTest' --tests '*KeyModelsMatchTest' \
  --tests '*KeySelectorsMatchTest' --tests '*LayoutAssemblyMatchTest'
# a652f64cc, text keyboard (the cache test is checked by then, so only the two layout tests)
--tests '*TextKeyboardMatchTest' \
  --tests '*LayoutAssemblyMatchTest.everyBundledLayoutModeAndRetainedPresetMatches' \
  --tests '*LayoutAssemblyMatchTest.seededMissingReferencesEmptyRowsSelectorsAndHintSettingsMatch'
# 2c76c1088, glide classifier
--tests '*SwipeIndexTest.theDictionarysWordsRankAsBefore' --tests '*SwipeIndexTest.oddWordsRankAsBefore' \
  --tests '*SwipeIndexTest.strangeSwipesRankAsBefore'
# c050132b4, user dictionary
--tests '*SettingsWordsMatchTest' --tests '*SettingsWordsTest'
```

Each follows `REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun`.

The third branch's are whole commands, as two of them run other modules' tests. The lib family
names three of the backup tests alone: their other tests hold Rust's tapes, which refuse the
variable.

```sh
# 153d569da, app
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsMigrationMatchTest' --tests '*SettingsCodecMatchTest' --tests '*SettingsNumericMatchTest' \
  --tests '*SettingsDefaultsMatchTest' --tests '*SettingsStoredFileMatchTest' --tests '*SettingsSubtypeMatchTest' \
  --tests '*BackupPlanMatchTest' --tests '*BackupArchiveMatchTest' --tests '*BackupFilesTest' \
  --tests '*SettingsBackupFlowTest' --tests '*SettingsLanguagesMatchTest' --tests '*SettingsUiStoredFileMatchTest'
# e34b159e2, lib
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*UtilityRulesMatchTest' --tests '*CrashTraceTest' --tests '*ExtensionArchiveMatchTest' \
  --tests '*ExtensionMetadataMatchTest' --tests '*SettingsExtensionImportMatchTest' \
  --tests '*BackupArchiveMatchTest.everyArchiveExtractsAsTheLegacyExtractionDid' \
  --tests '*BackupFilesTest.aBackupIsTheArchiveComposeMadeUnderTheNameItGave' \
  --tests '*BackupFilesTest.everyComposeBackupUnpacksToTheTreeComposeUnpacked' \
  :lib:kotlin:test --rerun --tests '*MimePolicyMatchTest'
# c9e59485d, rust boundary
REFERENCE_GOLDEN=write ./gradlew :lib:rust:testDebugUnitTest --rerun \
  --tests '*ClipboardMatchTest' --tests '*GlideTrailMatchTest' --tests '*MediaPresentationMatchTest' \
  --tests '*NlpPureMatchTest' --tests '*PanelRulesMatchTest' --tests '*RendererSmartbarTouchMatchTest' \
  --tests '*SmartbarMatchTest' --tests '*NlpMatchTest' --tests '*NlpHarnessMatchTest'
# 428ce96d1, settingsui's drag and scrollbar
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsScrollbarMatchTest' --tests '*SettingsDragMatchTest'
# 5876fe9f7, settingsui's licence screen
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*SettingsLicencesMatchTest'
```

The nine seed-gap goldens are written at the first four of these generators by tests that are not
on main: [golden-generators/seed-gaps](golden-generators/seed-gaps/README.md) keeps them as
patches, with the commands.

The fifth branch's, each at its generator commit. `9e73863f8` added each dialog's switch to the
two transaction tapes that `fc24ed43b` wrote, so the settings goldens are written at the later
one, where the references still are. Snygg's tests are `lib/snygg`'s.

```sh
# 9d6864f36, theme
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*.ime.theme.ThemeMatchTest'
# 6378593dd, snygg
REFERENCE_GOLDEN=write ./gradlew :lib:snygg:testDebugUnitTest --rerun \
  --tests '*SnyggGrammarMatchTest' --tests '*SnyggStylesheetMatchTest' --tests '*SnyggValueMatchTest' \
  --tests '*SnyggValueEdgesMatchTest' --tests '*SnyggValueCorpusTest' --tests '*SnyggCompilationMatchTest' \
  --tests '*SnyggEditorMatchTest' --tests '*RenderThemeMatchTest' --tests '*InlineChipMatchTest'
# 9e73863f8, settingsui's screens, theme editor and colour
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsUiMatchTest' --tests '*SettingsGroupOneMatchTest' --tests '*SettingsGroupTwoMatchTest' \
  --tests '*SettingsOtherThemeMatchTest' --tests '*SettingsExtensionsMatchTest' \
  --tests '*SettingsExtensionEditorMatchTest' --tests '*SettingsThemeEditorMatchTest' \
  --tests '*SettingsDerivationMatchTest'
```

The sixth branch's, each at its generator commit. `5562d0823` named the label resources in the
key graph, subtype and smartbar traces, and wrote those seven goldens again from the references,
which are still there, so those three families are written at it. `SubtypeMatchTest` is named by
its package, as `SettingsSubtypeMatchTest` holds Rust's tapes; the layout assembly's cache test
holds the second branch's, so its two layout tests are named alone.

```sh
# 1f5e56b3c, accessibility labels
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*RendererAccessibilityMatchTest'
# a684ad379, the Compose touch controller
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*RendererTouchMatchTest'
# de885d9f9, the swipe and glide detectors
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*GesturesMatchTest'
# 5562d0823, the key graph, the subtypes and the smartbar's choices
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*KeyGraphMatchTest' --tests '*.ime.core.SubtypeMatchTest' --tests '*SmartbarActionsMatchTest'
# ab8a579b2, the layout assembly
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*LayoutAssemblyMatchTest.everyBundledLayoutModeAndRetainedPresetMatches' \
  --tests '*LayoutAssemblyMatchTest.seededMissingReferencesEmptyRowsSelectorsAndHintSettingsMatch'
# 93d44e40e, the popup grid and set
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*.ime.popup.PopupMatchTest' --tests '*RendererPopupMatchTest'
```

The seventh branch's, at `b3b407663`. lib/rust has a `SubtypeMatchTest` of its own besides app's
`ime.core` one, so it is named in full.

```sh
# b3b407663, the inline copies
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*SystemProgressMatchTest'
REFERENCE_GOLDEN=write ./gradlew :lib:rust:testDebugUnitTest --rerun \
  --tests '*ChromeSizingMatchTest' --tests '*OneHandedMatchTest' \
  --tests '*DictationSegmentationMatchTest' --tests '*PanelScrollMatchTest' \
  --tests 'com.jtn0123.audiowhisper.rust.SubtypeMatchTest'
```

The eighth branch's, at its two generator commits. Where a class also holds a tape of the code
under test, which refuses the variable, only the method with the reference's tape is named.

```sh
# 2b822c1de, the frozen functions
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun --tests '*RendererHoldDelayMatchTest'
REFERENCE_GOLDEN=write ./gradlew :lib:rust:testDebugUnitTest --rerun \
  --tests '*ChromeMinimumTargetMatchTest' --tests '*PanelPresentationMatchTest' \
  --tests '*PanelSelectionMatchTest' --tests '*RenderContentMatchTest'
# 738e37aa6, the other frozen rules
REFERENCE_GOLDEN=write ./gradlew :app:testDebugUnitTest --rerun \
  --tests '*SettingsThemesMatchTest.theBoxesListTheIndexAsThemeManagerScreenGroupedAndSortedIt'
REFERENCE_GOLDEN=write ./gradlew :lib:rust:testDebugUnitTest --rerun \
  --tests '*ClipboardDialogMatchTest' --tests '*ClipboardMenuMatchTest' \
  --tests '*ClipboardPresentationMatchTest' --tests '*ClipboardTouchMatchTest' \
  --tests '*DictationPreviewMatchTest' --tests '*ExtractChromeMatchTest' \
  --tests '*PanelPresentationMatchTest.overflowCountAndHistoryMoveMenuMatchComposePrecedence' \
  --tests 'com.jtn0123.audiowhisper.rust.SubtypeMatchTest.sheetAndUnderlyingKeyboardRemainBottomAligned'
```

The nlp family's goldens are no longer all main's answers. `fe49b7f86` fixed the stale strip tap
(below), which changes two of the three traces, and no reference is left to write them from.
They were written from the Rust at that commit after review: for one run with the variable set,
`TypingTraceMatchTest` made its tape with `GoldenTape.ofReference("typing-trace-$seed")` and
finished it after the trace, in place of `GoldenTape.check`, and was then put back. Write them
again the same way.

Three tests needed repeatable inputs before a digest could hold them:

* `ModelCheckTraceTest` sets each written file's time from a counter, not the clock. It records
  keys with its temporary folder written as `<dir>`.
* `ReadingTraceTest`'s fake tells a message by its name, not its resource id, which moves
  whenever a string is added.
* `GifSearchTraceTest` already set every file it writes to the trace's own clock.

`MicTraceTest` holds Rust to main's answer, except for the WAV files main looped on or crashed
over. For those it holds Rust to the intended refusal, and the golden records that refusal.

**The device comparisons' goldens.** The fourth branch wrote 17 more, 6,585 bytes for 652,340
answers: 11 on emulator-5556 into `app/src/androidTest/assets/golden`, a1's 5 on the host (the
shipped dictionary's two in `app/src/test/a1-goldens/golden`, which the test APK packs as assets
too, and three in `app/src/test/resources/golden`), and the extension maintainer's JVM golden
beside those three.

| Family | Generator | Files | Bytes | Answers | Written on | Tests |
|---|---|---:|---:|---:|---|---|
| gif | `edbf3a46d` | 1 | 256 | 2 | emulator | `RendererFixtureTest`'s GIF search check, run by `FixtureInstrumentation` |
| extension | `667dfaf3f` | 2 | 1,369 | 614,310 | emulator, host | `ExtensionDeviceReplay`; `ExtensionMaintainerMatchTest` |
| boundary (reader) | `82ce8e4c8` | 1 | 517 | 6,000 | emulator | `BoundaryReplay` |
| a1 | `77fad0eed` | 5 | 2,360 | 32,002 | host | `A1SessionMatchTest`; `A1Instrumentation` checks the shipped dictionary's two |
| tts | `5a6fd6530` | 1 | 277 | 5 | emulator | `TtsInstrumentation` |
| dictation | `eac842e6a` | 7 | 1,806 | 21 | emulator | `DictationInstrumentation` |

To write a device family's goldens again, check out its generator commit and run
`device-goldens.py` on an emulator of your own, then copy the files to the branch:

```sh
git switch --detach eac842e6a     # dictation; gif edbf3a46d, extension 667dfaf3f, boundary 82ce8e4c8, tts 5a6fd6530
export ANDROID_HOME=$(sed -n 's/^sdk.dir=//p' local.properties) ANDROID_SERIAL=<your emulator>
python3 -I scripts/device-goldens.py OUTPUT write dictation
python3 -I scripts/device-goldens.py OUTPUT check dictation --runs 2
```

The extension maintainer's JVM golden is written as the JVM families' are, with
`REFERENCE_GOLDEN=write` and `--tests '*ExtensionMaintainerMatchTest'` at `667dfaf3f`. a1's are
written on the host at `77fad0eed` with `--tests '*A1SessionMatchTest'`; `device-goldens.py write
a1` refuses and says how, including moving the shipped dictionary's two to
`app/src/test/a1-goldens/golden`. The tts and dictation goldens hold the speech models'
floating-point output on that emulator, which a phone may not match (owed-checks P37).

### Proof

Each script ran at `0500aa74f` (the references) and at the family's deletion commit (the goldens),
before the branch was rebased onto `29cb06dcd`. That rebase brought the plain-View root, which
changes no dictation, reader or gif code or test and no file a case edits.
"Caught" is the script's own verdict.

| Family | Script | Before | After |
|---|---|---|---|
| dictation | `phase6-mutations.py --family dictation` | 16 of 16 | 16 of 16 |
| dictation | `dictation-mutations.py state` | 2 of 2 | 2 of 2 |
| dictation | `edges-mutations.py --part dictation` | 21 of 21 | 21 of 21, by the same targets |
| dictation, reader | `wire-mutation.py renumbered-followed` | builds and passes | builds and passes |
| reader | `phase6-mutations.py --family reader` | 29 of 33 | the same 29 of 33 |
| reader | `tts-mutations.py tts` | 3 of 3 | 3 of 3 |
| reader | `edges-mutations.py --part reading` | 33 of 33 | 33 of 33, by the same targets |
| reader | `edges-mutations.py --part voice` | 16 of 16 | 16 of 16, by the same targets |
| gif | `phase6-mutations.py --family gif` | 50 of 50 | 50 of 50 |
| gif | `edges-mutations.py --part gif` | 34 of 34 | 34 of 34, by the same targets |

The wire case is a renumbering that both sides follow, so it must pass at both ends: that shows
the goldens hold answers, not wire codes.

Four reader cases survive at both ends, so the goldens lose none:

* `cut-at-a-leading-space` and `area-saturates` are equivalent mutants. `split_long` trims what
  is left of a sentence before it looks for a space, so the space is never at index 0. A visible
  area is the product of two `i32` differences, which always fits in an `i64`, so wrapping and
  saturating multiplication agree.
* `middle-dot-kept` and `start-moves` were taken for gaps in the seeded inputs, which the
  reference had too. `start-moves` was one: `PlaybackQueueMatchTest` never ends a block ahead of
  the head. `middle-dot-kept` was not: the case never compiled, and the script counts that as not
  caught. Both are settled since ([the mutation gaps, settled](#the-mutation-gaps-settled)).

`edges-mutations.py --part gif` ran into the two-hour limit on a background command at both
ends. Each stopped run's source was restored, and the cases it had not finished ran again by
name, at the same commit; the restored source passed after every part. The counts and targets
above join the parts at each end.

The second branch ran each family's cases at its cases commit, where the references still are,
and at its deletion commit. Main had not moved when the branch was gated, so these are the commits
that ship. Both ends of a row ran the same cases.

| Family | Script | Before | After |
|---|---|---|---|
| suggest | `phase6-mutations.py --family suggest` (`d20a65e7a`, `255f3324b`) | 38 of 46 | 39 of 46 |
| suggest | `consolidation-mutations.py learner glide` | 2 of 2 | 2 of 2 |
| nlp | `phase6-mutations.py --family nlp` (`bd7b38e71`, `7a92198bf`) | 19 of 24 | the same 19 of 24 |
| input policy | `phase6-mutations.py --family input` (`afdf35bfb`, `a210c3be7`) | 37 of 39 | the same 37 of 39 |
| editor pair | `phase6-mutations.py --family editor` (`c2788a34a`, `23853d0ab`) | 36 of 41 | the same 36 of 41 |
| editor pair | `editor-mutations.py` (`c2788a34a`, `23853d0ab`) | 5 of 5 | 5 of 5 |
| editor pair | `input-mutations.py` (`c2788a34a`, `23853d0ab`) | 4 of 4 | 4 of 4 |
| keyboard models | `phase6-mutations.py --family keyboard`, 43 cases (`9797094d9`, `790c40672`) | 41 of 43 | the same 41 of 43 |
| text keyboard | the same, 16 cases (`0051bd697`, `6917e9829`) | 16 of 16 | 16 of 16 |
| glide | the same, 11 cases (`f86bd326a`, `6917e9829`) | 11 of 11 | 11 of 11 |
| user dictionary | the same, 21 cases (`19f318c40`, `7578ffdbe`) | 21 of 21 | 21 of 21 |

`habit-weight-at-the-boundary` is the one case caught only after: the golden is stronger than
its reference ([what was found](#what-moved-and-what-was-found)). `editor-mutations.py` had
stopped at its first case since `5725d2fed`; `3f23e8d5a` points its five cases at where their
lines are now, and it ran in that form at both ends. `input-mutations.py` faults the dispatcher's
lifecycle, the routing and the pointer policy. It ran at the editor pair's two commits, which
retired the dispatcher's and routing's copies; the pointer policy's copy had gone with the input
policy, so `rolling-multi-pointer` met goldens at both ends. All four were caught at both.

The strip-tap fix added two nlp cases, run by name at `fe49b7f86` with the rewritten goldens:
`stale-tap-refused` is caught by three of `StripTapTest`'s tests and the trace, and
`stale-tap-by-value` by `StripTapTest`'s replaced-row test and the trace. `14cc68f54` moved
`aim-setting-ignored` and `undone-always-counted` with the code they name, in this family and in
`typing-plan-mutations.py`; run by name there, both are caught in both scripts.

No case the references caught got past the goldens. 21 cases survive at both ends, so the
goldens lose none; the references let them through too:

* **input policy (2):** `done-shows-an-arrow` and `no-enter-action-ignored`. The test draws each
  key's options with `r.nextInt()`, and ENTER gets only 110 draws (11 modes by 10 types). Option
  6 with the flags clear comes up about once in 1,024 draws, and the no-enter difference about
  once in 170, so neither is reached.
* **keyboard (2):** `tld-shows-its-code` is an equivalent mutant: `URI_COMPONENT_TLD` is -255,
  already below `SPACE`, so dropping its own test changes no answer. `digits-in-a-query` is a gap
  in the seeded inputs: a query is drawn from an emoji's letter runs (`[A-Za-z]+`), random
  letters or odd characters, none of them a digit, so a query with a digit is never asked.
* **Not yet classified:** suggest's `zero-score-scored`, `trail-trusted-past-a-deletion`,
  `acronym-ahead-of-itself`, `replaced-at-another-start-in-nlp`, `undone-at-another-start-in-nlp`,
  `crlf-read-as-two-lines` and `ngram-step-at-the-boundary`; nlp's `arm-only-when-accepted`,
  `undo-with-a-selection`, `second-save-lost`, `undo-not-published` and `second-timer-dropped`;
  the editor pair's `select-in-a-raw-editor`, `backspace-word-without-immediate`,
  `unchanged-refresh-refused`, `late-by-one-more` and `stale-hold-accepted`. Each is a gap in
  the seeded inputs, an equivalent mutant, or a fault only a crate's own tests reach.

All 21 are settled since ([the mutation gaps, settled](#the-mutation-gaps-settled)).

The third branch ran each family's cases the same way, at its cases commit and at its deletion
commit; main had not moved when the branch was gated. Every case caught at both ends was caught by
the same targets (the script's named groups of test classes).

| Family | Script | Before | After |
|---|---|---|---|
| app | `phase6-mutations.py --family app` (`0ec0bd2f6`, `69b187850`) | 34 of 37 | the same 34 of 37 |
| lib | `phase6-mutations.py --family lib` (`0326b73ee`, `e80392ff8`) | 44 of 47 | the same 44 of 47 |
| lib: MIME filters | `phase6-mutations.py --family lib_mime` (`0326b73ee`, `e80392ff8`) | 6 of 6 | 6 of 6 |
| rust boundary | `phase6-mutations.py --family boundary` (`02b20a875`, `dc2825ad3`) | 56 of 60 | the same 56 of 60 |
| settingsui: drag, scrollbar | `phase6-mutations.py --family settings` (`001ca7d89`, `73511210c`) | 17 of 21 | the same 17 of 21 |
| settingsui: licences | `phase6-mutations.py --family settings_licences` (`56ceaa541`, `088772046`) | 20 of 20 | 20 of 20 |

`int-range-unchecked` first came out uncaught before: the Gradle daemon went away during its run,
and its report held no assertion failure at all. Run again by name at `0ec0bd2f6`, it is caught by
`SettingsCodecMatchTest`, as it is after.

No case the references caught got past the goldens. 14 cases are not counted at either end:

* **Caught, but not by an assertion (1):** app's `time-dot-refused`. Refusing a stored time whose
  ninth character is a dot stops `FlorisPreferenceModelImpl` from being built, so
  `SettingsDefaultsMatchTest` fails in its constructor, with an `IllegalStateException`, at both
  ends. The script counts only assertion failures. An assertion catches it now (below).
* **Gaps in the seeded inputs (13)**, which the references had too, closed since (below):
  * **app (2).** `history-unknown-field-allowed`: the only seeded history with an unknown field is
    `{"pinned":[],"recent":[],"unknown":1}`, whose empty lists read as the same empty history the
    refusal gives. `vendor-prefix-shortened`: no package offered starts with `dev.patrickgold`
    without starting with `dev.patrickgold.florisboard` (the six are empty, a space, a no-break
    space, the two FlorisBoard ids and the app's own).
  * **lib (3).** `theme-label-untrimmed`: a seeded label is one part, so it is all whitespace
    (refused as blank) or has nothing to trim. `relative-path-keeps-slash`: of the 10,040 values
    the reference-facts loop draws its paths from, only `//a/b` starts with a slash, and its
    10,000 draws do not take it. `extra-value-ignored`: both sides of a seeded comparison share
    one extra value, so comparing the extras gives 0 whenever both have one, as the mutant does.
  * **rust boundary (4).** `mime-wildcard-without-slash`: no concrete type starts with a
    wildcard's top-level type and goes on without a slash, as `textual/plain` would for
    `text/*`. `nlp-uri-is-prose`, which despite its name moves the web e-mail variation (0xd0) to
    the phonetic one (0xc0): the NLP test's eleven input types (1, 0x81, 0x91, 0xe1, 0x12, 0x21,
    0x11, 0x80001, 0x8021, 0x8011 and 0x80b1) have neither. `media-min-delay-1ms` and
    `media-visible-not-touched`: an upload is accepted only at an entry's next frame index, which
    the random traces draw from 0 to 65, so a run of 200 operations keeps about one first frame
    and rarely a second, and the scripted tail uses one id and delays of 100 and 200 ms. Neither
    change moves an answer: the trace reports each step's frame, earliest deadline, bytes and
    entry count, not which entry an eviction took.
  * **settingsui (4).** `history-only-last-sample`, `ring-of-nineteen`, `up-at-40-ms-stops` and
    `maximum-halved`: the gestures that would show them start or end at the bottom edge.
    "Batched history" and "up exactly 40 ms" start there, and the long drag and "samples sharing
    a millisecond" end there. The halved maximum, 10,500 px/s, would cap only a fling from the
    end, or the reversal, which reaches the top either way.

**The seed gaps, closed** (`test/seed-gaps`, 2026-12-05). Each of the 13 gaps now has inputs
that reach it, and `time-dot-refused` is caught by an assertion. Every input is made up.

| Family | Cases | The new inputs (test) |
|---|---|---|
| app | `history-unknown-field-allowed` | Histories with an unknown field beside non-empty pinned and recent lists (`SettingsCodecMatchTest.historiesWithAnUnknownFieldAndEntriesMatch`) |
| app | `vendor-prefix-shortened` | Ten packages around the vendor prefix: under `dev.patrickgold` but outside `dev.patrickgold.florisboard`, and near misses of both, at version codes 64 and 100 (`BackupPlanMatchTest.packagesBesideTheVendorPrefixMatch`) |
| app | `time-dot-refused` | 24 stored times, Jetpref's form and near misses, read and written back by `SettingsTimeSerializer` alone (`SettingsDefaultsMatchTest.storedTimesKeepJetprefsForm`) |
| lib | `theme-label-untrimmed` | 12 labels with ASCII or Unicode space around their text, through the theme editor and in a bundled theme's `extension.json` (`ExtensionMetadataMatchTest.labelsWithSpaceAroundTheirTextMatch`) |
| lib | `relative-path-keeps-slash`, `extra-value-ignored` | Reference facts for 11 paths, most led by a slash, under 12 schemes and authorities; versions alike but for their extra name and value, built and parsed (`UtilityRulesMatchTest.slashLedPathsAndVersionsDifferingInTheirExtraValue`) |
| rust boundary | `mime-wildcard-without-slash` | 16 types in every pair, `textual/plain` beside `text/*` among them (`ClipboardMatchTest.wildcardsBesideTypesSharingTheirFirstLetters`) |
| rust boundary | `nlp-uri-is-prose` | All 16 text variations, with no flag, auto-correct and no suggestions, in English and French: the policy, the candidate plan and the typing policy (`NlpMatchTest.everyTextVariationsPolicyMatches`) |
| rust boundary | `media-min-delay-1ms`, `media-visible-not-touched` | A two-frame animation at 8 delays from 0 to 25 ms, ticked each millisecond; three entries, one shown, then a fourth that evicts one, and every id asked after (`MediaPresentationMatchTest.shortDelaysAndTheEntryAnEvictionTakes`) |
| settingsui | `history-only-last-sample`, `ring-of-nineteen`, `up-at-40-ms-stops`, `maximum-halved` | 14 gestures, each started a fixed number of scroll steps down a list of 300 made-up user-dictionary words (54,822 px of room), each resting mid-content (`SettingsDragMatchTest.velocityRulesShowMidContent`) |

`time-dot-refused` needed the stored-time rule checked by itself. The model's own defaults are
read through it, so a rule that refuses them stops the model from being built.
`SettingsDefaultsMatchTest` now builds the model lazily, so the new test runs even then. Under the
fault, the test that reads the model still fails in its constructor, and the new one fails at its
tape.

The answers came from the references, not from the Rust. In a scratch worktree at each family's
generator commit (`153d569da`, `e34b159e2`, `c9e59485d`, `428ce96d1`), the same test was added with
the reference's call in place of main's. It recorded the reference's answers on
`GoldenTape.ofReference` and asserted that Rust gave the same. Each was written once and checked
twice. Every answer is in a new golden, one per test, named `<tape>-seed-gaps`, so every existing
golden is byte for byte unchanged. Those generator-side methods are not on main. They are kept as
patches against each generator, with the commands that write the nine again, in
[golden-generators/seed-gaps](golden-generators/seed-gaps/README.md). On main, Rust matches every
one, so no disagreement was found. At the generator the Compose drag and Rust gave exactly the same
position after every drag and every fling.

| Family | Before: the cases by name at `99f97a8a8` | After: the whole family, before the rebase |
|---|---|---|
| app | 0 of 3 | 37 of 37 |
| lib | 0 of 3 | 47 of 47 |
| rust boundary | 0 of 4 | 60 of 60 |
| settingsui: drag, scrollbar | 0 of 4 | 21 of 21 |

Each of the 14 fails its new test at the golden tape: app's in the `codec`, `backup` and `defaults`
targets, lib's in `extension` and `utility`, the boundary's in `clipboard`, `nlp` and `media`, and
settingsui's in `drag`. Every case caught before is caught again, and every restored source passed.
The app and settingsui families ran in one scratch worktree, and lib in another, beside the
boundary run, so no checkout ran two at once. They ran on this branch as it stood on `99f97a8a8`,
before its rebase onto main (that head, `03d86a38a`, was not kept). The rebase changed no test and
no golden, and at `dfce4a0ce` the 14 cases were run again by name: all 14 are caught.

The fourth branch ran each family's device cases on emulator-5556, at the family's generator
commit and at its deletion commit, before the branch was rebased onto `f2904bea0`; that rebase
adds files no case edits and no test these runs use. Before, a mutant must fail the reference's
own check on the device; after, the golden tape. A family whose reference a JVM test compared
too must fail that test by assertion at both ends. Every restored source passed, on the device
and the JVM.

| Family | Case (commits) | Before | After |
|---|---|---|---|
| gif | `typing-ignored` (`7fcf20f85`, `1444a7a00`) | caught: the reference's `ComparisonFailure` | caught: `gif-search-typing` |
| extension | `maintainer-email-and-url-swapped` (`8837f2a98`, `55d93ac3e`) | caught: the reference's parse check; on the JVM, caught | caught: `extension-maintainer-device`; on the JVM, caught |
| boundary | `resume-at-the-first-anchor` (`82ce8e4c8`, `5f931de4e`) | caught: the reference's resume check | caught: `boundary-reader` |
| a1 | `session-weight-given-not-chosen` (`77fad0eed`, `3618ddada`) | caught: `a1-decoder-main_en-US`; on the JVM, caught | the same |
| tts | `fewer-flow-steps` (`5a6fd6530`, `eab92b894`) | caught: the reference's parity check | caught: `tts-pocket-loona` |
| dictation | `threshold`, `tail-flush` (`eac842e6a`, `82e77004c`) | 2 of 2: parity with the references, at fixtures 0 and 5 | 2 of 2: the goldens of fixtures 0 and 5 |

Gif and extension ran at the scripts commit just after their generator, which changes no test or
production code. a1's reference never ran on a device, so the device checked the host's goldens at
both ends, while `A1SessionMatchTest` still compared with the reference at the generator. After
the dictation deletion, `dictation-proof.py` passed on all 7 fixtures twice: from freshly made
WAVs with 10 timings, and `--jni-free`, with `libsherpa-onnx-jni.so` mapped at none of the 7.

The fifth branch ran each family's cases where the references still are and where they are gone.
The runs were at the commits below before the branch was rebased twice, onto `b519ab284` and
`86a64e517`; those bring the zip and locale fixes, which change no file a case edits and no test
these runs use. Every case caught at both ends was caught by the same targets.

| Family | Script | Before | After |
|---|---|---|---|
| theme | `phase6-mutations.py --family theme` (`9f439f5d2`, `a167e0182`) | 27 of 31 | the same 27 of 31 |
| snygg | `phase6-mutations.py --family snygg` (`01f616f01`, `b332e432d`) | 46 of 47 | the same 46 of 47 |
| settingsui: the screens, theme editor and colour | `phase6-mutations.py --family settings_screens` (`bc1a18b32` and `27d28b2d3`, `09e87de0b` and `b332e432d`) | 63 of 64 | the same 63 of 64 |

Snygg's after run is at `b332e432d`, the deletion with one fix to three of its tests.
`SnyggEditorMatchTest`, `SnyggStylesheetMatchTest` and `SnyggValueCorpusTest` caught a failing step
and threw it again as a plain `java.lang.AssertionError` with the step or path, which the script
does not count. `rename-keeps-old-key` and `added-rule-wrong-set` failed the editor test that way
before. `b332e432d` throws it through kotlin.test's `fail(message, cause)` instead, and those two
ran again before with that change applied, and were caught. Settings ran its first 25 cases at
`bc1a18b32` and `09e87de0b`, and the rest at `27d28b2d3`, which fixes
`utility-action-always-shown` (run again there), and `b332e432d`; the three picker cases ran
before with `1a354e6ac`'s case module copied in. Three cases met a Gradle daemon
that went away, and their reports held no assertion failure at all: `chip-window-unkeyed` before,
and `confirm-swap` and theme's `abandoned-load-finishes` after. Each ran again by name at the same
commit.

No case the references caught got past the goldens. 6 cases are not counted at either end:

* **Caught, but not by an assertion (2):** theme's `clear-ignored` and `failure-kept`. A theme
  kept after a clear is asked for under a slot `ThemeUpdates` has dropped, so its map throws
  `NoSuchElementException`; a failed load reported as loaded makes it unwrap the failure, which
  throws the load's own `SnyggInvalidRuleException`. `ThemeMatchTest` fails at both ends, not by an
  assertion.
* **Equivalent mutants (3):**
  * theme's `abandoned-load-finishes`. `ThemeUpdates` answers every load step with `LOADED` in the
    same call, so no load is pending when an update starts, and resetting it changes nothing.
  * theme's `clear-not-reported`. Rust drops its loaded themes but `ThemeUpdates` keeps its map;
    Rust never hands out a slot twice, so no stale entry is asked for. It leaks the old themes
    until the next real clear, and changes no answer.
  * snygg's `weight-in-fifties`. A Kotlin weight reaches Rust as its keyword (`nativeKey`), and
    Rust makes weights only from keywords, all hundreds, so no weight that is not a hundred
    reaches the check.
* **Outside what the references compared (1):** settingsui's `hex-label-zero-line`, the colour
  dialog's label laid out zero lines tall. Neither the copy nor the goldens hold layout;
  `settings-ui-mutations.py` catches it in cargo (`settings_ui_other_theme`).

The sixth branch ran each family's cases at `0b218b734`, its last cases commit, where every
reference still is, and at `e6828f1c7`, its head before these docs, where none is. The runs were
at both before the branch was rebased onto `99f97a8a8`, which brings the Kotlin 2.5 bump and E46's
script fallback. That changes no file a case edits, and in the tests these runs use only four lines,
each a Kotlin 2.5 warning fix (`KeyGraphTrace`, `SubtypeTrace`, `GoldenTape`); every golden passes
at the rebased head. The docs commits after it change no file a case edits and no test. Every
case caught at both ends was caught by the same targets.

| Family | Script (`0b218b734`, `e6828f1c7`) | Before | After |
|---|---|---|---|
| gestures | `phase6-mutations.py --family gestures` | 19 of 19 | the same 19 of 19 |
| subtypes | `phase6-mutations.py --family subtypes` | 33 of 34 | the same 33 of 34 |
| touch | `phase6-mutations.py --family touch` | 14 of 17 | the same 14 of 17 |
| key graph | `phase6-mutations.py --family key_graph` | 68 of 73 | the same 68 of 73 |
| popups | `phase6-mutations.py --family popups` | 17 of 18 | the same 17 of 18 |
| layout assembly | `phase6-mutations.py --family assembly` | 17 of 18 | the same 17 of 18 |
| accessibility | `phase6-mutations.py --family accessibility` | 9 of 12 | the same 9 of 12 |

Subtypes and the key graph ran before in two batches each. Five cases met a build that failed
under them, and their reports held no counted assertion: subtypes' `blank-list-refused` and
touch's `shift-swipe-cancels-space` before, and subtypes' `repair-dropped` and assembly's
`hints-without-the-setting` after, each when a Gradle daemon disappeared, and subtypes'
`repaired-list-not-stored` after, when Kotlin's incremental compile failed to diff its classpath.
Each ran again by name at the same commit, and was caught.

No case the references caught got past the goldens. 14 cases are not counted at either end:

* **Caught, but not by an assertion (2):**
  * popups' `grid-initial-index-right`. An initial index one place to the right puts a key past
    the grid's end, so `crates/popup` indexes out of bounds (`grid.rs:154`), and the panic aborts
    the test JVM (exit 134, SIGABRT).
  * assembly's `merge-an-empty-layout-missing`. An empty layout taken for a missing one makes the
    hint alignment answer "missing assembled layout" (`assembly.rs:122`), which the JNI throws as
    `IllegalArgumentException` before either test compares anything.
* **Equivalent mutants (4):**
  * touch's `letter-swipe-after-a-move`. A pointer's `moved` is set only when a move's swipe is
    handled (`keyboard_touch.rs:186`), and a letter's arm (`keyboard_swipe.rs:34`) takes only an
    up, so a pointer that starts on a letter never has `moved` set. **Not strictly:** a layout
    update between press and lift could put a letter at the pointer's first key's index. A
    pointer now keeps its key's code, which makes the case equivalent again
    ([below](#a-pointer-keeps-its-key)).
  * key graph's `mapping-parsed-twice`. The cache only saves the second parse, which gives the
    same mapping.
  * key graph's `empty-slot-asked`. For an empty slot the flags set `BAR_ENABLED` either way, the
    icon is the toggle, the key icon is off and the label empty, so the answer asked for is unread.
  * accessibility's `top-level-domain-read-as-an-action`. Both paths hand the key's label back
    unless it is one of `symbol`'s single characters, and a top-level-domain key's label is a
    domain such as `.com`, or empty. **Not so:** the rule takes any label, and a domain key
    labelled `.` is read as a period by the original and not by the mutant
    ([below](#the-mutation-gaps-settled)).
* **Equivalent at the boundary (3):** the change never reaches what the test records.
  * subtypes' `active-asks-a-write`. `SubtypeSession.active()` keeps only the active subtype and
    drops the write flag.
  * key graph's `stand-in-key-goes-on`. When the platform has a question still to answer, the
    mutant carries on with a stand-in key instead of returning. `RustKeyboard.compute` answers
    and computes again until nothing is asked, and reads the keys after that last round, so the
    stand-in never reaches them; the trace records keys, popups and layout, not the questions.
  * key graph's `key-icon-on-every-action`. No Kotlin reads the `shown::KEY_ICON` column:
    `smartbar_token` (`icons/src/sites.rs:63`) uses the key icon only for `icon::KEY`, and the test
    records what is drawn and the label. Cargo's render tests read it (`smartbar_actions.rs`).
    The seventh branch dropped the column (`63712f371`), and the case with it from
    `key-graph-mutations.py`; this family's copy of the case stays uncounted. `0b3b50def` then
    dropped the encoder's branch it mutated ([below](#a-pointer-keeps-its-key)).
* **Gaps in the seeded inputs (5):**
  * touch's `glide-cancels-outside-on-pointer-up-only`. Seeded positions stay inside the keyboard
    (x 1–899, y 25–115), and the one scripted batch that leaves it, the overshoot, keeps its
    history inside.
  * touch's `velocity-ten-samples`. The tracker keeps 100 ms and clears after a gap over 40 ms,
    which half the seeded steps make, so it rarely holds more than ten samples, and only an up
    whose fling then crosses the threshold the other way would show it. The scripted gestures move
    at most twice.
  * key graph's `char-width-child-optional`. All 28 bundled CJK `char_width_selector`s, and the
    synthetic layouts', give both `full` and `half`.
  * accessibility's `delete-word-read-as-its-label`. No layout in the repository has a
    delete-word key (-8).
  * accessibility's `escape-shortened`. No layout has an escape key (27).

Inputs that reach a seed gap change the seeded answers, so those goldens would then be written
from the Rust after review. All 14 are settled since, without a golden ([the mutation gaps,
settled](#the-mutation-gaps-settled); [a pointer keeps its key](#a-pointer-keeps-its-key)).

The seventh branch ran its two families at `0ae293355`, its cases commit, where the six copies
still are, and at `7ca96162e`, its last deletion, where none is. The two commits after those
(`63712f371`, `fb85aea46`) change no file a case edits and no test these runs use, and every
golden passes at the branch's head. Every case caught at both ends was caught by the same target,
and the restored source passed at both.

| Family | Script (`0ae293355`, `7ca96162e`) | Before | After |
|---|---|---|---|
| system queue | `phase6-mutations.py --family system_queue` | 12 of 12 | 12 of 12 |
| the five lib/rust copies | `phase6-mutations.py --family inline_rules` | 39 of 41 | 40 of 41 |

By target, `inline_rules` caught chrome's 9 of 9, one-handed's 6 of 6, segmentation's 11 of 12 and
subtypes' 5 of 5 at both ends, and scroll's 8 of 9 before and 9 of 9 after.

No case the copies caught got past the goldens. Two were not caught by the copies:

* scroll's `rate-in-double-precision`, **caught by the golden only.** It keeps the spline's
  deceleration rate in double precision, where Compose rounds it to a float. That moves the
  positions by less than the 0.003 the copy's test allowed and the duration not at all, so the
  copy passed it; the golden holds every position exactly.
* segmentation's `preview-unbounded`, **not counted at either end:** a gap in the seeded inputs.
  It drops the cap that keeps a preview to its last 10 s (`PREVIEW_MAX`, 160,000 samples). The
  seeded test ends speech every 29 steps of at most 3,200 samples, so speech runs 89,600 samples
  at most, the recorded fixtures never reach the cap either, and no cargo test pins it. The
  eighth branch pins it (`908aa9630`), and `inline_rules` catches it now (below).

The eighth branch ran each family at its cases commit, where the copies still are: `hold_delay`
and `function_rules` at `a3e4dc5b8`, and `panel_functions` and `theme_grouping` at `84a38c8ed`. It
ran them again at `f7ee3f86b`, its last code commit, where none is left, with `inline_rules` for
the preview cap and the smartbar cases of `key-graph-mutations.py` and `typing-plan-mutations.py`
for `shown::ICON`. Every run was made before the branch was rebased onto `95acb8763`, at the same
commits under their earlier SHAs. That rebase brings the seed-gap branch's tests and goldens for
other families and changes no file a case edits and no test these runs use; each of the 20
commits' patches is unchanged. Every case caught at both ends was caught by the same target, and
the restored source passed at every run. `function_rules`' `label-keeps-the-key-width` was run
again alone at its cases commit, because the Gradle daemon died while it compiled; it was caught
then.

| Family | Script | Before | After |
|---|---|---|---|
| the hold delay | `phase6-mutations.py --family hold_delay` | 5 of 5 | 5 of 5 |
| the seven frozen functions | `phase6-mutations.py --family function_rules` | 32 of 32 | 32 of 32 |
| the nine other frozen rules | `phase6-mutations.py --family panel_functions` | 38 of 39 | 38 of 39 |
| the theme manager's grouping | `phase6-mutations.py --family theme_grouping` | 5 of 5 | 5 of 5 |
| the seventh branch's five lib/rust copies | `phase6-mutations.py --family inline_rules` | 40 of 41 (the seventh branch's after) | 41 of 41 |
| the smartbar plan | `key-graph-mutations.py`, its 12 smartbar cases | not run | 12 of 12 |
| the smartbar plan | `typing-plan-mutations.py`, its 17 smartbar cases | not run | 17 of 17 |

By target, `function_rules` caught the minimum target's 6 of 6, the editing tiles' 7 of 7, the
cells' 3 of 3, the tone choices' 4 of 4, the phone labels' 6 of 6 and the selection's 6 of 6, and
`panel_functions` the clear dialog's 5 of 5, the menu's 8 of 8, the grid's 4 of 4, the touch
targets' 5 of 5, the extract row's 4 of 4, the overflow rules' 4 of 4, the sheet's 5 of 5 and the
preview ellipsis's 3 of 4, at both ends. The smartbar runs were made only at the head, since only
the head drops the column; no case of either script names it, and every one is caught there.

No case the copies caught got past the goldens. One was not caught at either end:

* the preview ellipsis's `newest-character-dropped`, taken then for an equivalent mutant under
  the test's measure, which it is not. It skips two grapheme clusters before the first candidate,
  where `start_ellipsis` skips one. `DictationPreviewMatchTest` measures every UTF-16 unit, the
  ellipsis too, at one advance, so `…` and the text less its oldest cluster are as wide as the
  text, which did not fit, only when that cluster is one unit, as in every seeded label. A cluster
  of two units reaches it ([the mutation gaps, settled](#the-mutation-gaps-settled)).

#### The mutation gaps, settled

`test/mutation-gaps` (2026-12-05, host only) settled the 38 cases the branches above left
uncounted: the first branch's two reader cases, the second branch's 21, the sixth branch's 14 and
the eighth branch's one. Each is now caught at an assertion, left to the cargo script whose crate
tests catch it, or left out as an equivalent mutant, but for one still owed, settled since
([a pointer keeps its key](#a-pointer-keeps-its-key)). Every expected value is reasoned from the
rule: a frozen reference's code in git history, upstream FlorisBoard or AOSP, or the rule's own
documentation, and each new test says which in a comment. None was
recorded from the Rust, and no golden is new or changed. No production code changed.

| Family | Case | Verdict | Caught now by |
|---|---|---|---|
| reader | `middle-dot-kept` | not a gap but a case that never compiled: dropping U+00B7 left eight entries in a `[u16; 9]`. It now puts a second no-break space where the dot was, and run so at the base, the golden already catches it | `ReaderRulesMatchTest`: `joinedBlocksMatch`'s golden, and the new `everyListBulletIsDroppedFromABlocksStart` |
| reader | `start-moves` | seed gap | new `PlaybackQueueMatchTest.aBlockIsStartedOnceTheHeadPassesItsBeginning`: a block written from 100 to 500, asked at 200 |
| preview ellipsis | `newest-character-dropped` | seed gap, not an equivalent mutant | new `DictationPreviewMatchTest.onlyTheOldestClusterGoesWhenThatIsEnough`: oldest clusters of two units, a surrogate pair and an `e` with a combining accent |
| keyboard | `digits-in-a-query` | seed gap | new `EmojiMatchTest.aQueryHoldsOnlyLetters`: `validateInputQuery`'s `^[A-Za-z]*$` refuses a digit anywhere |
| input policy | `done-shows-an-arrow`, `no-enter-action-ignored` | seed gaps: about once in 1,024 and once in 170 ENTER draws, of which the golden makes 110 | new `InputPolicyMatchTest` test, "enter shows the editor's action unless it asks for a plain return" |
| suggest | `trail-trusted-past-a-deletion` | seed gap: the seeded trails never keep a word | new `SuggestRulesMatchTest.aWordTypedWholeSinceADeletionTeachesWhereItWasTapped` |
| suggest | `ngram-step-at-the-boundary` | seed gap: the dictionary's n-grams never flip an order by a thousandth a step | new `BoundaryGlideMatchTest.anNgramTakesAQuarterAndAHundredthPerStepOffItsGuess` |
| suggest | `replaced-at-another-start-in-nlp`, `undone-at-another-start-in-nlp` | seed gaps in the trace, which always learns at start 2. `WordLearnerTest` asserted both through the same Rust learner, but no script ran it | `WordLearnerTest`, now the family's `learner` target |
| nlp | `second-timer-dropped` | the trace never asks for a second save | `TypingEventsTest`, now the family's `events` target |
| nlp | `arm-only-when-accepted`, `undo-with-a-selection`, `second-save-lost`, `undo-not-published` | only the crate's own tests reach them | `cargo:nlp`, in `typing-plan-mutations.py` |
| editor pair | `select-in-a-raw-editor` | seed gap | new `EditorBoundaryTest` test, "a raw editor refuses to move the selection and leaves the field alone" |
| editor pair | `backspace-word-without-immediate` | seed gap: the flow's editor always had the setting on | new `EditorBoundaryTest` test, "a backspace after a glide takes the whole word only when the setting asks" |
| editor pair | `late-by-one-more` | seed gap | new `EditorBoundaryTest` test, "an update is late only while a later edit of the keyboard's own is still owed" |
| editor pair | `stale-hold-accepted` | seed gap: no hold result came from two presses back | new `InputDispatchMatchTest` test, "a timer from any earlier press, not only the last, cannot block or repeat a newer one" |
| touch | `glide-cancels-outside-on-pointer-up-only` | seed gap | new `RendererTouchMatchTest.aMoveBatchWhollyOutsideTheKeyboardEndsTheGlide` |
| touch | `velocity-ten-samples` | seed gap | new `RendererTouchMatchTest.aLiftsVelocityFitsTheNewestTwentySamples`: twenty samples read past the swipe threshold over all 20 and below it over the last ten |
| accessibility | `delete-word-read-as-its-label`, `escape-shortened`, `top-level-domain-read-as-an-action` | seed gaps; the third is not the equivalent mutant it was taken for | new `RendererAccessibilityMatchTest.deleteWordEscapeAndDomainKeysAreReadAsTheFrozenRulesReadThem` |
| key graph | `char-width-child-optional`, `mapping-parsed-twice`, `stand-in-key-goes-on` | only the crate's own tests reach them | `cargo:keygraph`, in `key-graph-mutations.py` |
| key graph | `empty-slot-asked` | only the render crate's tests reach it | `cargo:smartbar_actions`, in `key-graph-mutations.py` |
| popups | `grid-initial-index-right` | caught only by a crash | new `PopupMatchTest.aPopupOpensOnThePlaceOverTheKeyAtEitherEdge`, run alone as the `opening` target |
| layout assembly | `merge-an-empty-layout-missing` | caught only by a crash | new `LayoutAssemblyMatchTest.anEmptyLayoutMergesAsALayoutNotAsAMissingOne`, run alone as the `empty` target |
| subtypes | `active-asks-a-write` | only the crate's own test reaches it | `cargo:imesubtype`, in `subtype-mutations.py` |

The nine faults only a crate's tests reach leave their `phase6-mutations.py` families with a
pointer to the script that runs them, as the scripts' own docstrings say; this runner counts JVM
tests only. Run by name on the branch, each script gives "caught by" its crate for every one, each
at a test's assertion.

Six equivalent mutants leave their families, each under a "Left out as equivalent" note:

* keyboard's `tld-shows-its-code`. `URI_COMPONENT_TLD` is -255, already below `SPACE`.
* suggest's `zero-score-scored`: a score of 0 gives 0 by the formula too; `acronym-ahead-of-itself`:
  the search skips the acronym's own index, so `>=` and `>` agree; and `crlf-read-as-two-lines`:
  it changes only the count of empty lines, which both stores that read lines drop. Suggest's
  cargo test `splits_as_read_lines_does` catches the last in `lines()` itself.
* the editor pair's `unchanged-refresh-refused`. Only `REFRESH` reaches that branch, it edits and
  queues nothing either way, and its one caller, `refreshComposing`, drops the flag.
* the key graph's `key-icon-on-every-action`. `smartbar_token` reads its key argument only for
  `icon::KEY`, the one icon the rule already passes the answered icon for. `0b3b50def` removed
  the encoder's branch that chose the argument, so the case has nothing left to mutate, and its
  note went with it.

The two crashes are not production bugs. With prioritized keys, a wrong initial place indexes
past the popup grid (`grid.rs:154`), and the release profile aborts on a panic by design; the
original never leaves the grid. The assembly's seeded test records merges on a tape that compares
only at powers of two, and before then the hint alignment refuses the empty merge, which the JNI
throws; the original never refuses an empty layout. Each case now runs against its new test
alone, so the seeded test's crash cannot take the report with it.

One was left owed: touch's `letter-swipe-after-a-move`. The scene update replaced the keys
without cancelling a pointer that was down, and the swipe handler read the pointer's first key by
its index. A space or delete swipe that had moved the cursor, followed by a layout whose key at
that index was a letter, reached the letter's arm with `moved` set, where the original refused the
letter swipe and the mutant fired it. Upstream keeps the pressed key itself and goes on with the
space or delete swipe. A production decision settles it, as upstream does: a pointer keeps
the key it went down on ([a pointer keeps its key](#a-pointer-keeps-its-key)).

The whole runs also found a broken case outside the 38: nlp's `candidate-id-lost` has not
compiled since `fe49b7f86`, whose `idOf` takes a candidate that is not null, so its `if (false)`
lost the smart cast. Kept as `candidate != null && false`, it is caught by the trace's golden
(`TypingTraceMatchTest.kt:27`).

Before is `767dc53d3`, the branch's base, with the case modules as the earlier branches left them.
Keyboard, suggest and the key graph ran whole there; the other families ran the cases at issue by
name. After is each whole family at `06f7e6c7d`, the last code commit before the nlp case's fix,
which ran by name at `898fe88e7`. Every run was made before the branch was rebased onto
`881bc40b8` and then `0359d8c34`, at the same commits under their earlier SHAs. Neither rebase
changes a file a case edits, and the full gate at the head runs every test these runs use.

| Family | Before, at `767dc53d3` | After |
|---|---|---|
| reader | by name, 0 of 2; with `middle-dot-kept` made to compile, it is caught | 31 of 33 |
| preview ellipsis (`panel_functions`) | by name, 0 of 1 | 39 of 39 |
| keyboard | 89 of 91, the whole family | 90 of 90 |
| input policy | by name, 0 of 2 | 39 of 39 |
| suggest | 39 of 46, the whole family | 43 of 43 |
| nlp | by name, 0 of 5 | 21 of 22; 22 of 22 with `candidate-id-lost` fixed |
| editor pair | by name, 0 of 5 | 40 of 40 |
| touch | by name, 0 of 3 | 16 of 17 |
| accessibility | by name, 0 of 3 | 12 of 12 |
| key graph | 68 of 73, the whole family | 68 of 68 |
| popups | by name, 0 of 1 | 18 of 18 |
| layout assembly | by name, 0 of 1 | 18 of 18 |
| subtypes | by name, 0 of 1 | 33 of 33 |

The reader's two survivors after are the first branch's equivalent mutants, `cut-at-a-leading-space`
and `area-saturates` (above), and touch's is `letter-swipe-after-a-move`, settled since
([a pointer keeps its key](#a-pointer-keeps-its-key)). Every case newly caught fails at an
assertion: in the new test the table above names, in the existing test a family now names, or
in a golden, for the two cases made to compile. Every restored source passed.
Two runs took a second pass. At the base, keyboard's `cr-not-a-line-end` met a Gradle daemon
that disappeared, which the runner counts as a survivor; run again by name at the same commit, it
was caught, so the base counts 89 of 91, not 88. After, the editor family's run reached its
two-hour limit with 39 of 40 caught and none missed; the last case, `previous-subtype-is-next`, ran
by name at the same commit, was caught, and that run's restored source passed.

#### A pointer keeps its key

`fix/pointer-keeps-its-key` (2026-12-05) settles the case left owed above, touch's
`letter-swipe-after-a-move`, by a production decision: a pointer keeps the key it went down on,
as upstream's pointer does and as Gboard does. A space or delete swipe goes on after a layout
update.

**Who read a key by its index.** A scene update (`awnative/src/render.rs:157`) replaces
`scene.keys` and leaves the pointers, the popup, the pressed set and the press bubble as they
were. A pointer stored its keys as indexes, its first (`initial`) and its current (`active`), so
each of these readers took whatever key the update had put at that index:

| Reader | What it read | Acting on another key, it would |
|---|---|---|
| the swipe arms (`keyboard_swipe.rs:18`, `:21`) | the first key's code, and the current key's for a shift | turn a space or delete swipe into a letter's, or a shift slid onto space into nothing |
| a move's precise swipe (`keyboard_touch.rs:177`) | the first key's code, for `always` | judge a step past the last point by another key's rule |
| the lift's selection delete (`keyboard_touch.rs:240`) | whether the first key is delete | leave a delete swipe's selection undeleted |
| glide's swipe-key exemption (`glide_touch.rs:80`) | the first key's code | end a space swipe that leaves the keyboard as a glide |
| a second finger's roll (`keyboard_touch.rs:138`) | the held key's code | let go of a held shift as a letter is let go |
| a hold's plan and its feedback (`keyboard_touch.rs:84`, `:110`) | the held key's code | open a letter's popup on a held space |
| the pressed codes (`record`, `keyboard_touch.rs:292`) | the code now at the released index | keep shift pressed after its release, so a delete swipe goes on selecting with shift |

These stay by index, by design. `KEY_DOWN`, `KEY_UP`, `KEY_CANCEL`, `OPEN_POPUP` and
`POPUP_SELECT` carry an index that Kotlin resolves on its own snapshot, with the key's
`computedDataOnDown` (`RustKeyboardView.kt:319`–`359`). A move tests the current key's bounds to
see a finger slide off. `scene.pressed`, the press bubble and the popup's anchor draw at an index,
and each looks it up with `.get`, so a shorter list of keys cannot crash them.

**The fix** (`18468b7bb`). A pointer takes its key's code as the finger comes onto it: `initial`
is the first key's code, and `active_code` the current key's beside its index. The touch layer
keeps the code each held key went down with, by index, and a release lets go of that code. Every
reader above reads those. A hold still needs its index to name a key, since the popup opens by
index. A code that changes in place, as a letter's does with shift, keeps its kind (space,
delete, shift, or above space), and every reader decides by kind, so taking the code at the down
changes nothing a reader decides.

**What production does.** None of these readers could act on another key in production.
`RustKeyboardView.update` cancels every pointer, in Kotlin and natively, whenever the keyboard
object changes (`RustKeyboardView.kt:106`–`109`), before the new keys reach Rust; while it stays
the same object, each index names the same `TextKey`. So nothing Kotlin is sent changes, and the
touch layer now holds the rule by itself, for any update that replaces the keys without a cancel.
Upstream goes further: `TextKeyboardLayoutController` keeps the `TextKey` objects themselves
(`initialKey`, `activeKey`, lines 249–252), and setting its `keyboard` cancels nothing, so a swipe
goes on across a keyboard replacement. On the Rust renderer that swipe is cancelled. Matching it
would need Kotlin to stop cancelling and to keep each pointer's pressed `TextKey`, so its
`KEY_UP` names the key pressed rather than the new keyboard's key at that index. That is beyond
the touch code and was not built ([owed-checks](owed-checks.md#not-device-checks-but-still-owed)).
(Decided since, 2026-12-06: it is built. A replacement now cancels only the fingers on keys the
new keyboard lacks, and each kept key takes its old key's `computedDataOnDown`, matched by
identity, not index: [keyboard-replaced-touch](keyboard-replaced-touch.md).)

**Tests**, in `RendererTouchMatchTest`, each reasoned from the rule. Each runs a gesture, then an
update that puts a letter (code 99) at the pressed key's index, and asserts the gesture goes on
as its own key's:

| Test | Asserts |
|---|---|
| `aSpaceSwipeGoesOnMovingTheCursorAfterAnUpdate` | each of two 10 dp steps right after the update still moves the cursor right, and the lift fires no swipe action |
| `aDeleteSwipeGoesOnSelectingAndDeletesAfterAnUpdate` | each of two 10 dp steps left still selects, and the lift deletes the selection and fires no swipe action |
| `aHeldSpaceIsHeldAsSpaceAfterAnUpdate` | the hold fires the space's hold action and opens no popup |
| `aHeldShiftStaysDownForAnotherFingerAfterAnUpdate` | a second finger's down does not let go of the held shift |
| `aShiftLetGoOfNoLongerShiftsADeleteSwipeAfterAnUpdate` | after shift is let go, a delete swipe's selection is unshifted |
| `aShiftSlidOntoSpaceGoesOnAsASpaceSwipeAfterAnUpdate` | a shift slid onto space, then updated, still moves the cursor |
| `aSpaceSwipeLeavingTheKeyboardIsNoGlideExitAfterAnUpdate` | with glide on, a space swipe that leaves the keyboard still moves the cursor |

A 10 dp step is under half the swipe distance, so only a precise swipe under way, which takes
every move, turns it into a step of the cursor or the selection. Run against the base's touch
Rust (`bf754375b`'s `keyboard_touch.rs`, `keyboard_swipe.rs` and `glide_touch.rs`) with the tests
at `3a1c3e53d`, all seven fail, each at an assertion; with the fix all 14 of the class pass, and
every golden is unchanged.

**Proof.** The touch family whole at both ends, then the eight new cases by name at the head:

| Run | Cases | Caught |
|---|---:|---|
| before, at `bf754375b` | 17 | 16; `letter-swipe-after-a-move` is not |
| after, at `18468b7bb` | 24 | 23; `precise-swipe-reads-the-key-now-at-its-index` is not |
| the eight new cases, at `3a1c3e53d` | 8 | 8 |

The after family is the 17 less `letter-swipe-after-a-move`, plus eight cases that each put back
one reader's look-up by index. They cannot be put at the base, whose code already reads that way;
the seven tests failing against the base's Rust are their before. The one miss at `18468b7bb` was
the tests': the space and delete tests asserted their two 10 dp steps together, which together
pass half the swipe distance, so without a precise swipe's `always` the second step still moved
the cursor. `3a1c3e53d` asserts each step on its own. Every case caught at the head fails at an
assertion in an `AfterAnUpdate` test, run alone as the family's `update` target, and every
restored source passed:

| Case | Puts back by index | Caught at `3a1c3e53d` by |
|---|---|---|
| `swipe-reads-the-key-now-at-its-index` | the swipe arms' first key | the space (`:176`), delete (`:188`), shift-slid (`:230`) and glide (`:239`) tests |
| `shift-swipe-reads-the-key-now-at-its-index` | the shift arm's current key | the shift-slid test (`:230`) |
| `precise-swipe-reads-the-key-now-at-its-index` | a move's precise swipe | the space (`:176`) and delete (`:188`) tests |
| `deletes-by-the-key-now-at-its-index` | the lift's selection delete | the delete test (`:192`) |
| `holds-the-key-now-at-its-index` | a hold's plan | the held-space test (`:201`) |
| `rolls-the-key-now-at-its-index` | a second finger's roll | the held-shift test (`:209`) |
| `lets-go-of-the-key-now-at-its-index` | the pressed codes' release | the shift-let-go test (`:220`) |
| `glide-reads-the-key-now-at-its-index` | glide's swipe-key exemption | the glide test (`:239`) |

`letter-swipe-after-a-move` leaves the family under a "Left out as equivalent" note. Only a
pointer that went down on a letter reaches the letter's arm, and `moved` is set only when a move
is handled (`keyboard_touch.rs:199`), which no move of such a pointer is: every other arm needs
another key's code, and the letter's needs the lift. A scene update can no longer change the code
a pointer went down with.

**On a device.** emulator-5556 (`aw_keyboard_ssd`), muted, with the build of `0b3b50def`
installed by `scripts/install-dev.sh` (`3a1c3e53d` changes tests only), typing into the render
probe's field in each renderer: a space swipe left then right moved the cursor, read from where a
typed letter landed, and a delete swipe selected and deleted, each read from the field's length
and hash. The renderers behaved alike. The switch was checked by the keyboard window's layers
changing, and the setting was put back as it was. The app logged no crash, `FATAL` or ANR; the
one fatal signal in the log was the system's Bluetooth stack. A device cannot replace the keys
under a finger, since Kotlin cancels first, so this checks that the swipes still work, not the
rule itself, which the tests above hold.

**The smartbar encoder** (`0b3b50def`). `icons::smartbar_token` reads its key argument only for
`icon::KEY`, so the encoder's branch that passed 0 for every other icon chose nothing; it now
passes the key's answered icon always. That left the key graph family's
`key-icon-on-every-action` note with nothing to mutate, so it went too, and
`key-icon-token-lost`, in both scripts, follows the new text.

`key-icon-token-lost` is caught on both sides of `0b3b50def`, by name: at `18468b7bb` and at
`0b3b50def`, `phase6-mutations.py`'s key graph family catches it at its `smartbar` target, and
`key-graph-mutations.py` at `cargo:smartbar_actions` and `jvm:smartbar`, each with its restored
source passing. `SmartbarActionsMatchTest`, `KeyGraphMatchTest` and the render crate's 699 cargo
tests pass after it.

### Lines deleted

| Commit | What | Files deleted | Counted lines |
|---|---|---:|---:|
| `368849831` | the seven no test read | 7 | −713 |
| `c2606ae7a` | dictation | 10 | −742, +14 |
| `1dfaa30f7` | reader | 10 | −672, +2 |
| `4c7db78a2` | gif | 4 | −616 |
| `255f3324b` | suggest | 7 | −1,131, +6 |
| `7a92198bf` | nlp: the typing fan-out | 1 | −254 |
| `b484b7dcc` | nlp: the manager and Latin provider no test read | 2 | −669 |
| `a210c3be7` | input policy | 5 | −161 |
| `23853d0ab` | editor pair | 11 | −1,510, +65 |
| `790c40672` | keyboard models | 7 | −669 |
| `0e12ccfa7` | text keyboard | 3 | −436, +2 |
| `6917e9829` | glide classifier | 1 | −403 |
| `7578ffdbe` | user dictionary | 1 | −166, +25 |
| `69b187850` | app | 13 | −1,341, +10 |
| `e80392ff8` | lib | 8 | −845, +17 |
| `dc2825ad3` | rust boundary | 8 | −663 |
| `73511210c` | settingsui: drag and scrollbar | 2 | −100 |
| `088772046` | settingsui: licences | 1 | −74 |
| `1444a7a00` | gif: the SearchText facade (device) | 1 | −52, +38 |
| `55d93ac3e` | lib: the extension maintainer (device) | 1 | −77, +7 |
| `5f931de4e` | reader: the device reader | 1 | −160, +5 |
| `3618ddada` | suggest: the A1 references, with `SplitWordsTest` | 6 | −287, +81 |
| `eab92b894` | reader: the voice | 2 | −144, +21 |
| `82e77004c` | dictation: the device session | 8 | −549, +40 |
| `a167e0182` | theme | 2 | −481, +11 |
| `105faa2bf` | snygg | 21 | −2,681, +149 |
| `09e87de0b` | settingsui: the screens, theme editor and colour | 8 | −1,079, +241 |
| `b1ef39dce` | render: the accessibility labels | 1 | −61, +19 |
| `976f2b7cc` | render: the Compose touch controller | 4 | −505, +11 |
| `1696f4100` | gestures: the swipe and glide detectors | 2 | −368, +61 |
| `e543b1256` | subtypes, with the build row | 3 | −309, +101 |
| `afd282fcc` | render: the smartbar's choices | 1 | −127, +39 |
| `89d0f8dec` | render: the key graph | 1 | −474, +78 |
| `b34d7fd6e` | keyboard: the layout assembly | 1 | −151, +45 |
| `50a9ab8e5` | popup: the grid and set | 2 | −416, +58 |
| `57c2a6f73` | editor: `ReferenceEditorRange`, for production's `EditorRange` | 1 | −32, +6 |
| `e6828f1c7` | editor: the platform stand-ins, renamed | 0 | −7, +7 |
| `142c4f0bb` | reader: the system voice queue, inline | 0 | −25, +2 |
| `d0c00fea4` | chrome: the font scale and row heights, inline | 0 | −25, +7 |
| `22f2529ef` | chrome: the one-handed weights and buttons, inline | 0 | −27, +7 |
| `48c0155aa` | dictation: the phrase segmentation, inline | 0 | −52, +26 |
| `a8b49cf84` | panels: the fling spline, inline | 0 | −52, +6 |
| `7ca96162e` | subtypes: the subtype panel's rows, inline | 0 | −12, +2 |
| `605768ece` | render: the hold delay | 0 | −15, +2 |
| `9d2b619cc` | chrome: the minimum target | 0 | −13, +2 |
| `6002d334f` | panels: the editing tiles, cells and tone choices | 0 | −42, +6 |
| `fb0b839c2` | render: the phone pad's labels | 0 | −16, +2 |
| `ced1cbabd` | panels: the manual selection | 0 | −22, +2 |
| `80468126c` | clipboard: the clear dialog | 0 | −16, +2 |
| `74cef6d06` | clipboard: the menu plans | 0 | −31, +2 |
| `daf7991ec` | clipboard: the staggered grid | 0 | −18, +3 |
| `6289724f5` | clipboard: the touch targets | 0 | −22, +2 |
| `c79098420` | dictation: the preview's ellipsis | 0 | −13, +2 |
| `0ec72be01` | chrome: the extract row | 0 | −12, +2 |
| `5c38b4db5` | panels: the overflow count and history moves, inline | 0 | −10, +2 |
| `d1ab9b24f` | subtypes: the sheet's offsets, inline | 0 | −7, +2 |
| `0eb6c8be5` | settings: the theme manager's grouping | 0 | −9, +2 |

Across the first branch the Kotlin is −2,639 and +206 counted lines (`GoldenTape` and its test
are 176 of the added). The mutation scripts and cases add 325 lines of Python, and cargo gains
the four tests that moved. Across the second the Kotlin is −5,136 and +143 counted lines (net
−4,993), the cases add 589 lines of Python, and cargo is unchanged. A deletion's added lines are
helpers that outlive their reference: `SpacingAdapter` (renamed from `ReferenceSpacingAdapter`),
`SwipeWordsFixtures` and `RecordingUserDictionaryDao`.

Across the third branch the Kotlin is −2,769 and +138 counted lines (net −2,631); the deleted
files alone are 2,720 of them (app 1,208, lib 757, boundary 603, settingsui 152). The cases add 432
lines of Python, and `phase6-mutations.py` takes a family's `TASK`, for the plain JVM module
`lib/kotlin`, whose tests run as `test` (+9, −6). The build loses org.json and TagSoup: four lines
of `app/build.gradle.kts` and four of the version catalogue. Cargo is unchanged.

Across the fourth branch the Kotlin and Java are −1,329 and +428 counted lines (net −901); the
deleted files alone are 997 of them (dictation 487, reader 254, suggest 187 with `SplitWordsTest`,
lib 58, gif 11). Its Python is +531 and −89 lines, most of it the two new scripts,
`device-goldens.py` and `device-mutations.py`. Cargo is unchanged.

Across the fifth branch the Kotlin is −4,477 and +1,122 counted lines (net −3,355); the deleted
files alone are 3,356 of them (Snygg 2,339, settingsui 581, theme 436). Most of the added lines
are the generators' recording, which the deletions keep: the settings drivers now read each row's
kind, choices and slider bounds from Rust's nodes, where they read the copies' row models. The
cases add 398 lines of Python. `lib/snygg`'s tests take `lib/rust`'s test fixtures, for
`GoldenTape`: one line of its build file. Cargo is unchanged.

Across the sixth branch the Kotlin and Java are −2,395 and +550 counted lines (net −1,845); the
deleted reference files alone are 1,720 of them (the key graph 287, the touch controller 480, the
popup grid and set 324, the detectors 272, the subtypes 126, the layout assembly 92, the smartbar
64, the accessibility labels 49, `ReferenceEditorRange` 26). `e543b1256` also folds the two
subtype trace sides into one file, `SubtypeTraceSide.kt`. Most of the added lines are the
generators' recording, which the deletions keep. The cases add 482 lines of Python, and
`subtype-mutations.py`'s docstring says its trace checks goldens now (two lines). Cargo is
unchanged.

Across the seventh branch the tests' Kotlin is −214 and +115 counted lines (net −99); the six
copies alone are 98 of them (the fling spline 33, the segmentation 25, the system queue 17, the
one-handed rules 11, the chrome sizing 8, the subtype panel 4). No file is deleted: each copy was
declared in the test that used it. Most of the added lines are the generator's recording, which
the deletions keep, and the segmentation test's `Fed`, which holds the audio the copy's ring
held. The cases add 128 lines of Python. Production Kotlin loses one counted line (`Subtype`'s
annotation; the ledger is tightened), `key-graph-mutations.py` loses one case (two lines), and
cargo's tests are as many as before: the render test's two `KEY_ICON` asserts became checks of
`ICON` and `DRAWN`.

Across the eighth branch the tests' Kotlin is −182 and +61 counted lines (net −121); the 16 copies
alone are 132 of them (the seven functions the seventh branch named 57, the seven named plain
`reference` 71, the two inline rules 4). No file is deleted: each copy was declared in the test
that used it. The added lines are each tape's recording, which the deletions keep, and the
segmentation test's check of the preview cap (17). The cases add 211 lines of Python. Production
Kotlin is unchanged. Cargo gains the preview cap's test, and its render tests lose their three
`ICON` asserts, each beside a `DRAWN` assert that checks the same thing.

### What moved, and what was found

* **Into cargo.** `AudioHistoryTest`'s three tests of its copy alone became tests of the Rust
  history they stood for (`dictation::segmentation`). `ReleasedOnceTest` tested only its copy, since
  production's `ReleasedOnce` went in `a4e630fd6`. Its repeated-close case is now
  `reader::generator`'s `close_frees_once_however_often_it_is_called`; use after close and use in
  progress were already covered there. Several adapter tests (`PhrasesTest`, `SpokenTest`,
  `MicKeyTest`, `FollowAlongTest`, `ScreenRulesTest`) keep every case and call the bindings
  (`DictationRules`, `LegacyDictation`, `MicKeyState`, `ReaderRules`, `ScreenWalkRules`), where
  they called the copies of the Kotlin adapters over them.
* **What went with the references:** `FakeNet` and `FakeConnection` in `GifHarness.kt`, which
  only the reference's fetches used. `GiphyFormatException`, `ReferenceReadAloud` and
  `ReferenceWindow` were declared in the reference files, and the tests that called them for the
  reference's side now record only the Rust's answers. Also the JDK 22 `URLEncoder` workaround, which only the reference's URLs
  needed. The goldens hold the URLs the Rust
  builds, which are Android's and JDK 21's.
* **A stale mutation case.** `dictation-mutations.py`'s `late-result` had matched nothing since
  `9a269ccb2`, when the session started matching `events::FINAL` rather than the string
  `"final"`. State mode stopped at that case before running it, at both ends. `7c7dff12f` points
  it at the match arm, and the table's state counts are from that version, at both ends. It is
  the second such case: the owed `--check` mode in
  [owed-checks](owed-checks.md#not-device-checks-but-still-owed) would have caught it.
* **Not a reference file.** `lib/rust`'s `DictationSegmentationMatchTest.kt` holds a private
  `ReferenceSegmentation` class. It is not one of the 166 files and was left alone. The seventh
  branch retired it with five more copies declared inside tests
  ([what happened](#what-happened)).

The second branch:

* **Two goldens are stronger than their references.** `ReferenceBoundaryGlideRanker` asked Rust's
  `SwipeRules` for its bonuses and order, so a fault in `glide_ranker.rs` moved both sides alike;
  the golden was written before any fault, and catches `habit-weight-at-the-boundary`, which the
  reference let through. `LayoutAssemblyMatchTest`'s snapshots built both sides' popups with
  production's `MutablePopupSet` (Rust's popup order) and the same `ReferenceKeyRules`, so only
  the flex and the geometry were compared; the golden pins the popup order as well.
* **A swipe frequency is recorded as the `Float` the glide classifier takes.** Off a phone the
  JVM's `exp` and Rust's differ in the last place of 35,333 of the doubles (18 in frequencies,
  35,315 in word lists), which the comparison already allowed as long as that `Float` agreed. A
  case moves the swipe cost per step by 1e-7 to show the `Float` still tells such a change.
* **A stale tap on the strip, in production since main, now fixed.** The typing trace takes a
  strip tap from the row the keyboard shows. `NlpSessionState`'s row is a `StateFlow`, which keeps
  the old objects when a list equal to them is published, and the session looked a tap up by
  identity among the objects it held, so a tap on a kept row carried no id and Rust refused it.
  Over the three seeds, 238 of 7,489 shows left the row holding old objects, and 11 of the 494 taps
  on the row hit one (8 picks and 3 removals); main's fan-out and the branch both refused all 11.
  * **The fix.** `fe49b7f86` takes a tap's id from its place in the row last published; the row is
    kept only when it equals that list, so the places line up. An object not in the row, as the
    auto-correction, is found by identity as before. Of the 11, 5 now go in (4 picks and 1
    removal). The other 6 stay refused, as is every tap whose own event empties the row: the trace
    configures the session on 7 in 10 editor changes, where production does on each, so a tap's
    event can carry a context the session has not had, and configuring it empties the row first.
    On main's path, 196 of 196 such taps with a found id were refused, and 287 of 287 with a found
    id that did not empty the row went in.
  * **The goldens.** Seed 7's only stale tap is one of the 6, so its golden is unchanged. Seed
    20261122's first tap now taken is event 42,653 and seed 424242's is event 7,931; every event's
    record from there to the end differs (7,347 and 42,069 of 50,000), because the two paths part
    there, and no earlier one does. Those two goldens were rewritten from the Rust after review.
  * **Why by place.** A lookup by value would find the same place on a kept row, since Rust never
    shows two candidates of one kind and text (`Session::filter`). It differs on a tap on an
    object of a row since replaced, when the new row shows the same word: main refused it, and a
    lookup by value would take it. Over the fix's three traces that is 1 of 9,096 taps and none of
    the 1,216 auto-corrections, so the place lookup changes the kept-row taps and nothing else.
    A new list on every publish would have to break `List`'s equality, and the row would be drawn
    again at every publish. Every tap and removal reaches the session through `event()`, so the
    frozen Compose strip and the Rust root, which only show the row, are unchanged.
  * **Proof.** `StripTapTest` fails 3 of its 5 tests on main. Two nlp mutation cases bring the
    refusal back (`stale-tap-refused`) and the lookup by value (`stale-tap-by-value`); both are
    caught (see [proof](#proof)).
  * **On the emulator.** On emulator-5556 the keyboard typed short made-up prefixes into the
    probe's field and tapped the strip, compared by hashes only. On the fix's build, 68 taps
    over six paths all went in: a fresh row; the last letter deleted and typed again, once and
    twice; the field tapped again; the cursor moved into the word; and Delete with the last
    letter as one two-finger tap. Each put the tapped word in and ended the composing region,
    except after the cursor move, where the word before the cursor was replaced. A build with
    main's lookup did the same on 50 of those taps, so none of these paths reached a kept row:
    in each, a different list came between two equal ones, or no equal list followed. A row is
    kept only when a second suggestion pass for the same word completes while the first list is
    still shown. The kept row is shown on the host, by `StripTapTest` and the trace; on a device
    it is owed ([owed-checks](owed-checks.md#emulator-checks-the-docs-owe), E55). Settings and
    learned words went back byte for byte; of the 13 files backed up, only `profileInstalled`
    differs, which Android's profile installer rewrites at each install. Since 2026-12-06
    ([strip-kept-row](strip-kept-row.md)): a second pass cannot keep the row in production,
    because each pass publishes an empty row before its list. Only `directly` publishes without
    one, which production calls for glide alone and the trace for every show. On emulator-5558 a
    glide kept a row 4 times, only while the finger was down.
* **Questions asked by name.** Key codes and predefined keys are asked in the order of their
  sorted names, not the order reflection lists fields in, which the JVM does not fix.
* **What stayed as helpers.** `ReferenceSwipeWordsFactory` was no copy of anything: it builds the
  production `SwipeWords` from a word list, and is now `SwipeWordsFixtures`.
  `ReferenceSpacingAdapter` is the spacing tests' way into Rust, now `SpacingAdapter`.
  `RecordingUserDictionaryDao`, which shared the user dictionary reference's file, has its own.
  The learner test's address check and the rules test's base letter stay as questions.
* **The user dictionary's intended differences.** Its frozen export is a literal,
  `frozenExport`, in Room's row order and the provider's. The drafts' outcome check counts refused,
  trimmed and written drafts from the native calls; the reference split the 4,045 refused into
  3,902 invalid and 143 its language had already. A file with a bad line wrote the lines before it
  under Compose, then threw; the native import writes nothing, which is still checked.
* **The per-step operations nothing called.** `14cc68f54` retired the NLP operations `AIM`,
  `TALLY` and `TALLY_CHANGED` from `crates/wire`, the generated boundary (three `NlpOp` entries and
  the `NlpAim`, `NlpTally` and `NlpTallyEvent` objects) and the session. They travel through
  `NlpNative.call`, so no native went: 466 stay, none hand-written. The typing plan's aim check now
  reads its own event row, and an undone correction's count is a session method the plan calls.
  Moving two of `typing-plan-mutations.py`'s cases with that code showed two others there, on the
  render path's `RendererSmartbar.kt`, have matched nothing since `c66e98a04`. The Compose-free
  render path points them at the Rust that holds that logic now, and both are caught
  ([phase3-compose-free-path](phase3-compose-free-path.md#the-check-no-compose-in-the-render-package)).
* **A third stale mutation script.** `editor-mutations.py` stopped at its first case,
  `invalid-finalize-batch`, at both ends: `5725d2fed` had named the editor's operations from
  `crates/wire`, and `32e62fb4a` had moved the reconciliation check into `Content::reported_by`.
  `3f23e8d5a` points each of its five cases at the same change on today's lines.

The third branch:

* **Exact where the comparisons allowed slack, with one rounded tape.** `SmartbarMatchTest`'s
  first test compared layouts within 0.002, and `SettingsDragMatchTest` flings within .01; Rust
  matched the references bit for bit on all 463,968 Smartbar fields and all 11 flings, so both
  tapes are exact. Floats are recorded with `Float.toString`, which round-trips. The scrollbar's
  alpha is the exception: Rust's cubic solve and Compose's `CubicBezierEasing` agree to 6.6e-7
  but differ in the last place on 48 of 522 frames. Its tape records alpha in ten-thousandths,
  where all 522 agree (at hundred-thousandths 2 would not), 30 times finer than the .003 the
  comparison allowed.
* **What took the reference's place in a check.** The drag test counted flings by the
  reference's velocity, which Rust does not report; it now counts the ups that move the content
  (six of eleven: the 60 ms rest, the 41 ms pause and the hold stop, and "batched history" and
  "up exactly 40 ms" fling forward from the end). The licence test still checks the Apache
  dialog's literal text, now of Rust's row.
* **Kept out of the goldens**, as what would change them without a change to the code under test
  (the lib family): the URLs in `src/main`'s sources, which `UtilityRulesMatchTest` walked for
  reference shapes (26 made-up shapes take their place); the app's MIME literals, which
  `MimePolicyMatchTest` read from `app/src/main` (the 13 it found are listed); the JDK's installed
  locales and their names (28 fixed real tags are recorded without names); Android string
  resource ids (messages record the name); and file listing order (manifests and trees are
  recorded in path order).
* **Tests that only borrowed a reference change mechanically** (the app family). The settings
  screens' defaults, and the held `ReferenceOtherThemeScreens`' theme and time reads, come from
  `FlorisPreferenceModelImpl`; `SettingsGroupOneMatchTest` reads slider bounds from
  `SettingsRules`; `SettingsOtherThemeMatchTest` writes a time as Jetpref's serializer did,
  `LocalTime.toString`; the write-cancellation test shows Jetpref's defect on a two-preference
  plain model; `SubtypeSessionTest` writes its saved JSON with `SettingsCodecs`. The backup tests'
  fixtures, which Compose's `ZipUtils.zip` wrote, are written by a few lines of `java.util.zip`.
* **The NLP pairing became a recording session.** `NlpMatchTest`'s `Pairing` put every call to the
  reference and to Rust side by side; it now records Rust's answer, snapshot and Smartbar words
  after each call, and the context row it was given moves to the test's companion.
  `PanelRulesMatchTest` feeds each history step the state Rust gave the step before.
* **What went with the references.** org.json and TagSoup were test dependencies only for the
  licence copy, so they leave the app's test classpath and the version catalogue.
* **Mutation runner.** `phase6-mutations.py` takes a family's `TASK`, for `lib/kotlin`'s plain JVM
  `test` task; every other family runs `testDebugUnitTest` as before.

The fourth branch:

* **`RendererFixtureTest` had never passed on a device** (`eaeb92d75`). It ran under
  AndroidJUnitRunner against the debug build, which R8 has shrunk since `eb5938459`, so its first
  call into the app died on a missing `kotlin.LazyKt`; and its assertions ran on the main thread,
  where a failure ends the process instead of failing the run. `FixtureInstrumentation` runs it
  now, with `-e gifSearch true` in a rendererFixture build.
* **The device boundary replay had crashed since `645281bf8`** (`3e2689d93`). The app stopped
  calling `PageText.find`, so R8 removed it and `Start` from the shrunk build, and `BoundaryReplay`
  died on the missing class before comparing anything. `suggest-fixture.pro` keeps the reader
  package, as `tts-fixture.pro` does.
* **a1's reference could not run on a device.** `awnative` builds the AOSP engine glue for the host
  only, so the device replay always compared its answers with the host's, by two accepted digests.
  Its goldens are written on the host. Its device case moved to the native session's weight: the
  old threshold case moved the reference too, so the reference comparison could never see it.
* **`ReferenceLatinSuggester` was no copy.** It runs the Rust suggester over any decoder, for the
  fake-decoder tests, so it is `FixtureSuggester` now, outside `a1/`. `SplitWordsTest` tested
  only the reference's splitter and went with it. The AutoCorrection, WordCase and WordCharacters
  adapters' tests call `SuggestRules`, as the JVM families' did. Nothing on a device runs the AOSP
  Java glue any more, so androidTest stops compiling it.
* **The TTS fixture no longer packs the old JNI** (`eab92b894`). A `ttsFixture` build packages
  the C API as a normal build does. Only `dictationFixture` builds carry `libsherpa-onnx-jni.so`,
  and only to make the fixture WAVs; `dictation-proof.py --jni-free` replaces its
  `--native-only --oracle`, since the goldens are the oracle now.
* **The dictation fixture WAVs were unseeded** (`eac842e6a`): Pocket speech that changed with every
  run, so no golden could hold them. They are seeded now, as the TTS comparison is, and every
  golden run makes them afresh; each check made the writing run's WAVs and answers.
* **The goldens are an emulator's.** The tts and dictation goldens hold the speech models'
  floating-point output on emulator-5556 (arm64-v8a, on Apple Silicon). The references used to run
  beside Rust on the same device, so no phone had to match an emulator before; whether the S24
  Ultra does is owed ([owed-checks P37](owed-checks.md#phone-checks-the-docs-owe)).
* **Whole-second file times** (`3a5075512`, `1f611c009`). On `/Volumes/2TB`'s HFS+, where the
  mutation worktrees live, a mutant or a restore written in the second a build ran looked no newer
  than that build: cargo reused the binary from before the write, and Gradle a same-length file's
  hash. `mutation_cases.write` stamps each write two whole seconds past the later of now and the
  file's old time. Three rounds of `correction-mutations.py`'s three fast cargo cases were wrong
  in all 9 runs without it and right in all 9 with it. All 72 mutate and restore writes in 29
  scripts use it, and `test_mutation_cases.py` fails any other.

The fifth branch:

* **The settings drivers read Rust's nodes.** The settings tests chose what to ask from the
  copies' row models: each row's kind, a dialog's choices, a slider's bounds, whether a dialog has
  a switch. They now read those from the nodes Rust draws, and record them, so the goldens hold
  each screen's shape as well as its answers. `SettingsGroupOneMatchTest`'s
  `referenceKeysAreDeclaredPreferencesAndBoundsAreFrozen` held the copy's slider keys and bounds
  to `SettingsRules`, and went with it; a slider's effects, which its bounds decide, are on the
  transaction tapes. The first generator left each dialog's switch off those two tapes, though
  the references compared it; `9e73863f8` records it.
* **What was never a copy moved.** `ReferenceOtherThemeScreens`' `PickerState` implements
  Jetpref's `JetPrefColorPickerState`, and its `setColor` and `color` are Jetpref's and Compose's
  own; it is now `SettingsThemeEditorColourMatchTest`'s, and the three picker cases fault the
  Rust round trip it is compared with. `ReferenceThemeEditor`'s `CustomRuleComparator` called
  production's `SnyggStylesheetEditor.compareRules` with `FlorisImeUi`'s element names; the test's
  natives make that call now. `SettingsGroupTwoMatchTest`'s `Facts`, the spell checker and model
  states it sets up, is fixture data and moved into the test.
* **A case that could not be caught** (`27d28b2d3`). `utility-action-always-shown` cut the
  `.shown(…)` call off a builder chain and left the chain dangling, so the mutant did not compile;
  it now removes the call whole. It was run again at both ends.
* **Goldens of the inputs.** `snygg-compile-inputs` records the element names
  `SnyggCompilationMatchTest` reads from `FlorisImeUi.kt`, with `KeyboardMode`'s and
  `InputShiftState`'s entries and the layouts' key codes, as `theme-trace-inputs` and
  `snygg-corpus-inputs` record theirs. A new element there fails the golden; it is written again
  from the Rust after review, as nlp's were, since no reference is left to write it from.

The sixth branch:

* **Label resources by name** (`5562d0823`). The key graph, subtype and smartbar traces recorded
  a label resource as `string <id>`. An `R.string` id moves whenever a string that sorts before it
  is added, so with the references gone those seven goldens would fail on an unrelated resource.
  The traces name the resource, as `ReadingTraceTest`'s fake already did, and the seven were
  written again from the references, every count the same.
* **The key graph's crash, told by a probe** (`89d0f8dec`). Main crashed building a keyboard when
  a question about its hint keys threw, since it computed them as it built. The Rust graph asks
  those questions first, in the default locale, and crashes computing instead. The trace tells
  the two apart with a throwaway graph that answers a throwing subtype-locale question with its
  own text, so the probe reaches every default-locale one. Over the three seeds the tapes hold 90,
  102 and 100 builds that crash and 447, 464 and 472 computes that do, as the references wrote.
* **Identities by first sight.** Popup sets and multi-text keys that the comparison paired one to
  one are recorded by the number the pair first saw them under. The pairing was a bijection, so
  the Rust side alone numbers them the same.
* **Coverage only a reference could report.** `PopupMatchTest` required each of 25 branches the
  reference grid logged (6 of the layout's, 19 of the pointer's) at least 100 times. Rust logs no
  branches, so those counts went; the tapes record every question with its answer, so they pin
  the inputs that reached them, and the two outcomes an answer shows, a finger on the popup and
  off it, are counted in their place. `KeyGraphMatchTest` no longer counts a "popup hint": Rust's
  popup keys carry no hint apart, and it shows as the hinted label, which is still counted.
* **The glide's aim** (`1696f4100`). The glide runs aimed each touch from what the detector
  follows, which was the reference's pointer data. It is the production detector's own mirror of
  Rust's glide now, read through reflection since it is private; the tapes matching show the two
  never parted. `ReferenceMotionEvent`'s fields are a private `Event` in `GlideGestureComparison`:
  it stood in for Android's `MotionEvent`, so it is test data, not moved code.
* **One subtype side** (`e543b1256`). The draws that shape each step read the one keyboard's
  settings, which the deleted comparison held equal to main's at every state, so the questions
  are the ones the tapes were written from. The trace runs in 80 s instead of about 210.
  Its dispatcher is drained with a do-while, where a `while` whose body was `Unit` drew
  `UNUSED_EXPRESSION` at every test compile. The branch made that fix, and main's `c80893ae3`
  made the same one, so the rebase kept main's; the tapes are unchanged.
* **`EditorRange` never moved** (`57c2a6f73`). It is still the editor core's range type
  (`EditorInstance`, `EditorContent`), and `ReferenceEditorRange` was it under another name, so
  the fake input connection and the platform's word lookup use it.
* **A wire column only cargo reads.** `key-icon-on-every-action` (in [proof](#proof)) showed
  that the smartbar plan's `shown::KEY_ICON` is read by no Kotlin: what is drawn is
  `shown::DRAWN`, which takes a key's icon only for a key action. `crates/render`'s
  `smartbar_actions` tests were its only readers, and the seventh branch dropped the column
  (`63712f371`).
* **`GoldenTape.ofReference` has no caller but its own test.** Every reference that wrote a tape
  is gone. It stays for writing a golden again at its generator commit (above), and for the nlp
  family's recipe.

The seventh branch:

* **Six copies, found by their declarations.** A sweep for `class`, `object` and `interface`
  declarations named `Reference*`, not for files so named, found six inside test files. With
  them retired it finds none anywhere in the tests.
* **Eight frozen functions, which that sweep does not count.** Frozen copies also sit in test
  files as functions named `reference*`: app's `RendererHoldDelayMatchTest.referenceHoldDelay`;
  lib/rust's `ChromeMinimumTargetMatchTest.referenceTarget`, `PanelPresentationMatchTest`'s
  `referenceEditing`, `referenceCells` and `referenceChoices`,
  `RenderContentMatchTest.referencePhoneLabel` and `PanelSelectionMatchTest.referenceSelection`;
  and androidTest's `IconGoldenDump.referenceIconPath` (`RendererIcons.kt`'s `iconPath` at
  `29cb06dcd`). They are 80 counted lines. The eighth branch retired seven and kept
  `referenceIconPath` ([its verdicts](#the-eighth-branchs-verdicts)).
* **The segmentation's audio.** `ReferenceSegmentation` handed a phrase its samples from its own
  ring. The test now keeps all it fed (`Fed`) and refuses a slice outside that, so the questions
  are the same and none reaches past what was fed. An answer records a slice as its size and
  content hash, since a phrase runs to 400,000 samples.
* **The fling spline, exactly.** `PanelScrollMatchTest` compared the duration exactly and the two
  positions within 0.003. The golden holds all three exactly: Rust matched the copy bit for bit
  at all 5,562 points, so the test is stricter, and passes.
* **`Subtype`'s `@Serializable` is gone** (`fb85aea46`). Nothing has serialized `Subtype` since
  `69b187850`. No serializer call, `Json` call, keep rule or reflection names it, and no
  serializable class holds one. The stored list, `localization__subtypes`, is JSON text that
  Rust's settings codec reads and writes, as it has since `586890ba1`, so an old install's list
  never passes through the annotation. On emulator-5556 a subtype added with this build was
  stored, read back unchanged after a force-stop, and drawn by Rust and by Compose.
  `SubtypePreset`, `SubtypeLayoutMap` and `SubtypeNlpProviderMap` keep theirs: extensions'
  `extension.json` is parsed into them.
* **The smartbar plan's `shown::KEY_ICON` is gone** (`63712f371`). Rust still works out the key's
  icon for `icons::smartbar_token`; only the column went, and with it `key-graph-mutations.py`'s
  `key-icon-on-every-action`, which then changed nothing any reader sees. The natives are
  unchanged at 464. The plan's `shown::ICON` was the same kind, and the eighth branch dropped it
  (`f7ee3f86b`).

The eighth branch:

* **Nine more frozen rules, by a wider sweep.** The seventh branch's sweep found the functions
  named `reference*` with a suffix. Seven more frozen copies are functions named plain `reference`,
  and two tests worked their expected answer out inline from a frozen formula
  (`PanelPresentationMatchTest`'s overflow count and history moves, and `SubtypeMatchTest`'s sheet
  offsets). With the 16 retired, the only functions named `reference*` left in the tests are
  `referenceIconPath`, `ReferenceSnyggPalette`'s `referenceSnyggPalette` and
  `SnyggEditorMatchTest`'s local `reference` ([kept, and why](#kept-and-why)).
* **The dictation preview's cap is pinned** (`908aa9630`). A preview holds at most the last 10 s
  of speech (`PREVIEW_MAX`, 160,000 samples), and no recorded or seeded input reached it. A cargo
  test in `dictation::segmentation` and a plain JVM check in `DictationSegmentationMatchTest` now
  hold 15 s of speech: 15 previews, the last 5 capped, each exactly the last 160,000 samples
  fed. Neither is a golden.
* **The smartbar plan's `shown::ICON` is gone** (`f7ee3f86b`). Nothing in Kotlin read it:
  `SmartbarShown` reads `CODE`, `FLAGS`, `LABEL` and `DRAWN`, the Compose smartbar draws from
  `QuickAction` and never sees the plan, and no test or androidTest names `SmartbarActionPlan` or
  `SmartbarIcon`. Its only readers were three asserts in cargo's render tests, each beside a
  `DRAWN` assert that checks the same thing. Rust still plans each action's `SmartbarIcon` and
  picks `DRAWN` from it, so a row is `CODE`, `FLAGS`, `LABEL` and `DRAWN`. Production Kotlin,
  which reads the generated constants by name, and the natives are unchanged.
* **`compareRules` has no caller in main code.** `SnyggStylesheetEditor.compareRules` is in
  lib/snygg's main sources, but only two tests call it: `SnyggEditorMatchTest` and
  `SettingsThemeEditorMatchTest`. Nothing in `app/src/main` or any `lib/*/src/main` does.

### The fifth branch's verdicts

Each reference held for the render path, and Snygg's five, against the three cases the lead set:
**1**, its answers are goldens; **2**, a comparison with the real library supersedes it; **3**, it
guards Compose code that still ships, and stays. None is case 3: the Compose keyboard and settings
screens these copied are gone from main or are Rust's.

| Reference | Case | Now held by |
|---|---|---|
| `ReferenceThemeManager`, `ReferenceFlorisImeThemeBaseStyle` | 1 | `ThemeMatchTest`'s 5 (`theme-trace-*`, `theme-base`) |
| Snygg's grammar: `ReferenceSnyggRule`, `ReferenceSnyggAttributes`, `ReferenceSnyggStylesheet` | 1 | `snygg-grammar-*`, `snygg-sheet-*`, `snygg-corpus-inputs` |
| Snygg's values: the 12 under `reference/` (`ReferenceSnyggAppearanceValue` among them), `ReferenceSnyggPropertyCodec`, `ReferenceSnyggValueBridge` | 1 | `snygg-value-*`, `snygg-property-codec` |
| Snygg's editor: `ReferenceSnyggStylesheetEditor`, `ReferenceSnyggPropertySetEditor`, `ReferenceSnyggSpec` | 1 | `snygg-editor` |
| `ReferenceSnyggTheme` | 1 | `snygg-compile-*`, `snygg-render-*`, `snygg-inline-chip-*`; the chip test still builds its palettes with materialkolor |
| `ReferenceSettingsScreens` | 1 | `settings-ui-*` (not `settings-ui-stored-files`, the app family's) |
| `ReferenceGroupOneScreens` | 1 | `settings-group-one-*`, `settings-plurals`, `settings-routes` |
| `ReferenceGroupTwoScreens` | 1 | `settings-group-two-*` |
| `ReferenceOtherThemeScreens` | 1, and 2 for `PickerState` | `settings-other-theme-*`; `SettingsThemeEditorColourMatchTest` against Jetpref |
| `ReferenceExtensionScreens` | 1 | `settings-extensions-*` |
| `ReferenceExtensionEditor` | 1 | `settings-extension-editor-*` |
| `ReferenceThemeEditor` | 1, and production's comparator | `settings-theme-property-names`; `compareRules` itself |
| `ReferenceColorSerializer` | 1 | `settings-colour-serializer` |

The palette maths these never held is case 2 already: `PaletteMatchTest` and `PaletteArtDiff`
compare Rust's palette with materialkolor itself (`PaletteArtDiff` on a device), and
`ReferenceSnyggPalette` stays with them in the render path's tests.

### The sixth branch's verdicts

The 16 left, against the same three cases. **None is case 3.** Each of the 14 retired was a
frozen copy, and its test compared Rust with the copy, never with a class that ships, so the
golden of the copy's answers holds what the copy held. The Compose fallback, which ships until
step K, still runs its own Kotlin for three of them: the accessibility labels, the touch
controller and the key graph. Nothing compared Rust with those classes before, and nothing does
now; the copies held them as they were when copied, and the goldens hold the same answers. The
rest of what they copied asks Rust now.

| Reference | Case | What it copied, and where that is now | Now held by |
|---|---|---|---|
| `ReferenceAccessibilityLabels` | 1 | Compose's `QuickAction.computeDisplayName` and button rules, and LatinIME's key descriptions. The fallback still ships the first two (`QuickAction.kt`, `QuickActionButton`) | `accessibility-keys`, `accessibility-actions` |
| `ReferenceRendererTouch`, `ReferenceRendererSwipe`, `ReferenceRendererModels`, `ReferenceRendererVelocity` | 1 | `TextKeyboardLayoutController` and `TextKeyboardSwipe` at `7c0b8183`, and Android 16's `VelocityTracker`. The fallback still ships the controller, changed four times since (`c826ca10e`, `3ca0b093e`, `6ed55a7a5`, `f944eb043`) | `renderer-touch-*` (5) |
| `ReferenceSwipeGesture`, `ReferenceGlideTypingGesture` | 1 | `SwipeGesture.Detector` and `GlideTypingGesture.Detector`, now wrappers over `crates/gestures` | `gestures-swipes`, `gestures-edges`, `gestures-glides` |
| `ReferenceKeyboardSubtypes`, `ReferenceSubtypeBuildRow` | 1 | main's `SubtypeManager` and the key graph's build row and cache key; `SubtypeManager` keeps its list in Rust's `SubtypeSession` now | `subtypes-*` (3) |
| `ReferenceSmartbarActions` | 1 | `RendererSmartbar`'s Compose-era choices (`f1fdf3f34`), Rust's `SmartbarShown` now | `smartbar-actions` |
| `ReferenceKeyGraph` | 1 | `b10bee9b1`'s `TextKeyboard`, `TextKey.compute`, `LayoutManager.mergeLayouts`, popup merging and evaluator. The fallback still ships them until step K, one line changed since (`c66e98a04`) | `key-graph-*` (3) |
| `ReferenceLayoutAssembly` | 1 | `LayoutManager`'s assembly (`310e74a02`), production's `LayoutAssembly` over `crates/keys` now | `layout-assembly-bundled`, `layout-assembly-seeded` |
| `ReferencePopupGrid`, `ReferencePopupSet` | 1 | the extended popup's grid and `MutablePopupSet` (`72f16306f`), now wrappers over `crates/popup` | `popup-*` (4), `renderer-popups` |
| `ReferenceEditorRange` | 2, in effect | production's `EditorRange`, which still ships, under another name | the fakes use `EditorRange` |
| `ReferencePlatform`, with `ReferenceCaps.java` | none: no copy | stand-ins for Android's ICU breaks, platform facts and `TextUtils.getCapsMode` | renamed `FixturePlatform` and `FixtureCaps.java` |

### The seventh branch's verdicts

The six copies declared inside test files, against the same three cases. **None is case 3,** and
none is case 2. Each test compared Rust with its copy, never with a class that ships, so the golden
of the copy's answers holds what the copy held. The Compose fallback, which ships until step K,
still lays out two of these itself: the one-handed panel's buttons (`OneHandedPanel`'s
`aspectRatio(1f)` and weighted remainder) and the subtype sheet's rows (`SelectSubtypePanel`).
Both are Compose layout in the app, which no lib/rust test can call, and nothing compared Rust
with them before. The rest of what they copied asks Rust now.

| Reference | Case | What it copied, and where that is now | Now held by |
|---|---|---|---|
| `ReferenceSystemQueue` | 1 | `Speaker.kt`'s live, start and last-sentence decisions; `Speaker` asks Rust's `PlayQueue.system` now | `system-queue` |
| `ReferenceChromeSizing` | 1 | `AppPrefs.fontSizeMultiplier` and `ProvideKeyboardRowBaseHeight`'s arithmetic; both ask `ImeChromeRules` now | `chrome-font-scale`, `chrome-row-heights` |
| `ReferenceOneHanded` | 1 | `FlorisImeUi`'s one-handed row weights, which ask `ImeChromeRules.oneHanded` now, and `OneHandedPanel`'s buttons, which the fallback still lays out | `one-handed-weights`, `one-handed-buttons` |
| `ReferenceSegmentation` | 1 | `PhraseListener`'s segmentation arithmetic; Rust's `dictation::segmentation` owns it now, and `PhraseListener` only feeds the microphone | `segmentation-recorded`, `segmentation-seeded` |
| `ReferencePanelScroll` | 1 | Compose's `AndroidFlingSpline` and `FlingCalculator`. They are internal to Compose and not on lib/rust's test classpath, so no test can hold Rust to the real ones; `PanelRules.scroll` flings the Rust panels | `panel-scroll-spline` |
| `ReferenceSubtypePanel` | 1 | `SelectSubtypePanel`'s rows; `SubtypeRules.rows` for the Rust sheet, while the fallback still lays out its own | `subtype-panel-rows` |

### The eighth branch's verdicts

The 17 frozen functions and inline rules, against the same three cases. **None of the 16 retired
is case 3,** and none is case 2. Each test compared Rust with its copy, never with a class that
ships, so the golden of the copy's answers holds what the copy held. The Compose fallback, which
ships until step K, still runs some of what they copied: the clipboard panel's dialog, grid,
menu and targets (`ClipboardInputLayout`), the overflow panel, the emoji history popup, the
subtype sheet, the text keys' phone labels and the dictation preview's ellipsis. Nothing compared
Rust with those before, and nothing does now. The rest of what they copied asks Rust now.

| Copy | Case | What it copied, and where that is now | Now held by |
|---|---|---|---|
| `referenceHoldDelay` | 1 | `InputEventDispatcher.determineLongPressDelay`, gone; the Rust renderer's semantic snapshot carries each key's hold delay | `renderer-hold-delays` |
| `referenceTarget` | 1 | Compose's `minimumInteractiveComponentSize`, with the next subtype row's clip; `ImeChromeRules.minimumTarget` | `chrome-minimum-targets` |
| `referenceEditing` | 1 | the editing tiles' hold, repeat and close policy before stage 3B6; `PanelRules.editing` | `panel-editing` |
| `referenceCells` | 1 | Compose's `GridCells.Adaptive`; `PanelRules.cells` | `panel-cells` |
| `referenceChoices` | 1 | `EmojiSet`'s base tone and variants; `PanelRules.emojiChoices` | `panel-emoji-choices` |
| `referencePhoneLabel` | 1 | `TextKeyButton`'s `isTelPadKey` and Compose's `BiasAlignment.align`; `RenderContentRules.phoneLabel` | `phone-labels` |
| `referenceSelection` | 1 | `KeyboardEditing`'s manual-selection flags; `PanelRules.selection` | `panel-selection` |
| `referenceIconPath` | none: no comparison | `iconPath` on Android's own `Path.approximate`; it writes the icons' golden (below) | itself, as the write path |
| `ClipboardDialogMatchTest`'s `reference` | 1 | the clear dialog's column and trailing button row; `PanelRules.clipboardDialog` | `clipboard-dialog` |
| `ClipboardMenuMatchTest`'s `reference` | 1 | `ClipboardInputLayout`'s filters, modal selection and clear plans; `PanelRules.clipboardMenu` | `clipboard-menu` |
| `ClipboardPresentationMatchTest`'s `reference` | 1 | the panel's `StaggeredGridCells` and shortest lane; `PanelRules.clipboardGrid` | `clipboard-grid` |
| `ClipboardTouchMatchTest`'s `reference` | 1 | Compose's 48dp minimum target, occlusion and viewport clip; `PanelRules.clipboardTargets` | `clipboard-targets` |
| `DictationPreviewMatchTest`'s `reference` | 1 | the preview's one-line `StartEllipsis`; `ImeChromeRules.startEllipsis` | `dictation-preview-ellipsis` |
| `ExtractChromeMatchTest`'s `reference` | 1 | the extract `SnyggRow`; `ImeChromeRules.extract` | `chrome-extract` |
| `PanelPresentationMatchTest`'s inline rule | 1 | `QuickActionsOverflowPanel`'s overflow count and `EmojiHistoryPopup`'s move menu; `PanelRules.overflowAndHistoryMoves` | `panel-overflow-moves` |
| `SubtypeMatchTest`'s inline rule | 1 | the bottom-aligned sheet and the input view's spacer; `SubtypeRules.geometry` | `subtype-sheet-geometry` |
| `SettingsThemesMatchTest`'s `reference` | 1 | `ThemeManagerScreen`'s grouping, gone; Rust's settings themes screen | `settings-themes-grouping` |

### Kept, and why

* **`ReferenceSnyggPalette`: kept, case 2.** It is the one `Reference*` file left, and not one of
  the inventory's: the render path added it. It is main's `snyggPalette` but for its return type,
  and it makes the palette through production's `materialYouScheme`, which Compose's
  `ProvideSnyggTheme` still calls. So `PaletteMatchTest` and `ThemeTrace` hold Rust's palette to
  materialkolor itself, not to a frozen answer. Retire it when nothing ships `materialYouScheme`.
* **Stand-ins for the platform, as fixtures.** `FixturePlatform` holds the ICU breaks and the
  platform facts `NativeEditorDriver` answers Rust's queries with, and `FixtureCaps.java` is
  Android's `TextUtils.getCapsMode`. They copy no code that moved, so there are no answers of
  theirs to record; `FixtureSuggester`, from the fourth branch, is the same kind.
* **Everything else in the inventory is retired:** the 26 held for the render path and Snygg's 5
  by the fifth branch ([its verdicts](#the-fifth-branchs-verdicts)), the 16 left by the sixth
  ([its verdicts](#the-sixth-branchs-verdicts)), the six declared inside test files by the
  seventh ([its verdicts](#the-seventh-branchs-verdicts)), and 16 frozen functions and inline
  rules by the eighth ([its verdicts](#the-eighth-branchs-verdicts)).
* **`referenceIconPath`: kept, the icons' golden's write path.** `IconGoldenDump`, under
  androidTest, flattens each icon with Android's own `Path.approximate`, as `RendererIcons.kt`'s
  `iconPath` did at `29cb06dcd`. `scripts/icon-golden.sh` turns what it prints into
  `crates/icons/tests/fixtures/golden.tsv`, which cargo checks on every run
  (`crates/icons/src/golden.rs`). So its answers are a golden already, and it is how that golden
  is written, as `GoldenTape.ofReference` is a JVM golden's. No test compares Rust with it at run
  time, and deleting it would leave the golden no way to be written again from the real platform.
* **`SnyggEditorMatchTest`'s local `reference`: kept, it checks Kotlin.** It is a frozen rule
  order, and the test holds lib/snygg's own `SnyggStylesheetEditor.compareRules` to it, not Rust.
  It is Kotlin against Kotlin, so no Rust answer would replace it; it goes when `compareRules`
  does, which only tests call ([what moved](#what-moved-and-what-was-found)).
* **Fixtures that hold a stored format.** `TtsChunkMatchTest`'s frozen constants,
  `SettingsWordsMatchTest`'s frozen export, `SettingsLanguagesMatchTest`'s stored form and the
  `compose*` helpers that build backups and archives are the data a test reads, not copies of
  rules that moved, so there are no answers of theirs to record.
