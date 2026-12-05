"""Typing suggestions' rules, suggester, learner, word stores and swipe ranking (SuggestRulesMatchTest,
LatinRulesMatchTest, WordStoresMatchTest, SwipeRulesMatchTest), the learner and glide ranker at the
JNI boundary (BoundaryLearnerMatchTest, BoundaryGlideMatchTest) and the learner behind the NLP
manager (NlpLearningMatchTest, and WordLearnerTest for a word finished or undone where the last one
began, which the seeded session almost never reaches). consolidation-mutations.py's `learner` and `glide` items break the
boundary too. The LatinIME port itself is latin-mutations.py's.

Left out as equivalent: scoring a correction whose decoder score is 0 (the formula gives 0 too: 0
times a weight in (0, 1]); letting the acronym's own index count as one ahead of it (the search for
one ahead skips that index, so `>=` and `>` agree); and taking a CR followed by a CR, not by an LF, as
one line break (that changes only how many empty lines a file has, and both stores that read lines
drop empty ones; suggest's cargo test splits_as_read_lines_does catches it in `lines` itself)."""
SUGGEST = 'lib/rust/crates/suggest/src/'
MODULE = ':app'
TARGETS = {
    'rules': ['*SuggestRulesMatchTest'],
    'latin': ['*LatinRulesMatchTest'],
    'stores': ['*WordStoresMatchTest'],
    'swipe': ['*SwipeRulesMatchTest'],
    'boundary-learner': ['*BoundaryLearnerMatchTest'],
    'boundary-glide': ['*BoundaryGlideMatchTest'],
    'nlp-learning': ['*NlpLearningMatchTest'],
    'learner': ['*WordLearnerTest'],
}
CASES = [
    # Characters, case and the words before: what a word is, and what it was typed after.
    ('at-sign-ends-a-word', SUGGEST + 'word_characters.rs', "'-' as u32, '@' as u32]", "'-' as u32, '-' as u32]",
     'rules'),
    ('one-capital-is-all-caps', SUGGEST + 'word_case.rs', 'if count > 1 && upper == count {',
     'if count > 0 && upper == count {', 'rules'),
    ('question-mark-not-a-sentence-end', SUGGEST + 'previous_words.rs', "[b'.' as u16, b'?' as u16, b'!' as u16]",
     "[b'.' as u16, b'!' as u16, b'!' as u16]", 'rules'),
    ('two-words-before', SUGGEST + 'previous_words.rs', 'pub const MAX_COUNT: usize = 3;',
     'pub const MAX_COUNT: usize = 2;', 'rules'),
    # Auto-correction's score, edit distance and base letters, and undoing one.
    ('transposition-misread', SUGGEST + 'auto_correction.rs', '&& b[j] == a[i - 1] {', '&& b[j] == a[i] {', 'rules'),
    ('base-letters-latin-1-only', SUGGEST + 'auto_correction.rs', 'Ok(unit) if code_point < BASE_CHARS_SIZE =>',
     'Ok(unit) if code_point < 0x100 =>', 'rules'),
    ('threshold-exclusive', SUGGEST + 'auto_correction.rs', 'suggestion.score) >= threshold',
     'suggestion.score) > threshold', 'rules'),
    ('undo-one-separator', SUGGEST + 'undo.rs', 'const MAX_SEPARATOR_LENGTH: i32 = 2;',
     'const MAX_SEPARATOR_LENGTH: i32 = 1;', 'rules'),
    # Taps: the layout, where a tap lands, and the trail of them.
    ('touch-past-the-edge', SUGGEST + 'qwerty.rs', 'Ok(moved.clamp(0, limit - 1))', 'Ok(moved.clamp(0, limit))', 'rules'),
    ('proximity-reaches-further', SUGGEST + 'qwerty.rs', 'const SEARCH_DISTANCE: f32 = 1.2;',
     'const SEARCH_DISTANCE: f32 = 1.3;', 'rules'),
    ('tap-limit-narrower', SUGGEST + 'tap.rs', 'pub const LIMIT: f32 = 0.6;', 'pub const LIMIT: f32 = 0.59;', 'rules'),
    ('zero-width-key-tapped', SUGGEST + 'tap.rs', 'if width <= 0.0 || height <= 0.0 {',
     'if width < 0.0 || height <= 0.0 {', 'rules'),
    ('trail-keeps-one-more', SUGGEST + 'tap.rs', 'while self.trail.len() > self.capacity {',
     'while self.trail.len() > self.capacity + 1 {', 'rules'),
    ('trail-trusted-past-a-deletion', SUGGEST + 'tap.rs', 'count <= self.since_deletion', 'count < self.since_deletion',
     'rules'),
    # The suggester: when it corrects, and what the strip holds.
    ('rarer-by-one-less', SUGGEST + 'suggester.rs', 'pub const RARER_BY: i32 = 50;', 'pub const RARER_BY: i32 = 49;',
     'latin'),
    ('one-letter-corrected', SUGGEST + 'suggester.rs', 'if code_point_count(typed) <= 1 {',
     'if code_point_count(typed) < 1 {', 'latin'),
    ('prediction-auto-corrects', SUGGEST + 'suggester.rs', 'if top.raw.is_prediction() || top.raw.is_shortcut() {',
     'if top.raw.is_shortcut() {', 'latin'),
    ('caps-typed-corrected', SUGGEST + 'suggester/strip.rs', '&& !is_mostly_caps(&state.typed)',
     '&& !is_mostly_caps(&state.typed[..0])', 'latin'),
    # The learner: addresses, sentence capitals and which word a finished word replaces.
    ('colon-not-an-address', SUGGEST + 'addresses.rs', "[b'@' as u16, b'/' as u16, b':' as u16]",
     "[b'@' as u16, b'/' as u16, b'/' as u16]", 'latin'),
    ('any-dot-an-address', SUGGEST + 'addresses.rs',
     '.any(|w| w[1] == DOT && is_letter_or_digit(w[0]) && is_letter_or_digit(w[2]))',
     '.any(|w| w[1] == DOT && is_letter_or_digit(w[0]))', 'latin'),
    ('replaced-at-no-position', SUGGEST + 'word_learner.rs',
     'let replaces = |last: &Learned| start >= 0 && last.start == start;',
     'let replaces = |last: &Learned| last.start == start;', 'latin'),
    ('capital-lowered-mid-sentence', SUGGEST + 'word_learner.rs',
     'let capital_only_for_sentence = case == WordCase::Capitalized && starts_sentence;',
     'let capital_only_for_sentence = case == WordCase::Capitalized;', 'latin'),
    ('capital-lowered-mid-sentence-at-the-boundary', SUGGEST + 'word_learner.rs',
     'let capital_only_for_sentence = case == WordCase::Capitalized && starts_sentence;',
     'let capital_only_for_sentence = case == WordCase::Capitalized;', 'boundary-learner'),
    ('known-word-lowered-at-the-boundary', SUGGEST + 'word_learner.rs',
     'if lower == word || lookup.probability(word)? != NOT_A_PROBABILITY {', 'if lower == word {', 'boundary-learner'),
    ('replaced-at-another-start-in-nlp', SUGGEST + 'word_learner.rs',
     'let replaces = |last: &Learned| start >= 0 && last.start == start;',
     'let replaces = |last: &Learned| start >= 0 && last.start != start;', 'learner'),
    ('undone-at-another-start-in-nlp', SUGGEST + 'word_learner.rs',
     '.is_some_and(|last| start >= 0 && last.start == start);',
     '.is_some_and(|last| start >= 0 && last.start != start);', 'learner'),
    # The word stores: learned words and pairs, kept words, personal words and their files.
    ('known-after-three', SUGGEST + 'learned_words.rs', 'pub const KNOWN_AFTER: i32 = 2;',
     'pub const KNOWN_AFTER: i32 = 3;', 'stores'),
    ('longest-word-one-shorter', SUGGEST + 'learned_words.rs', 'pub const MAX_WORD_LENGTH: usize = 48;',
     'pub const MAX_WORD_LENGTH: usize = 47;', 'stores'),
    ('pair-not-forgotten', SUGGEST + 'learned_words.rs', 'Some(&count) => self.pairs.put(pair, count - 1),',
     'Some(&count) => self.pairs.put(pair, count),', 'stores'),
    ('learned-completes-itself', SUGGEST + 'learned_words.rs', '&& key.len() > prefix.len() && key.starts_with(&prefix)',
     '&& key.len() >= prefix.len() && key.starts_with(&prefix)', 'stores'),
    ('header-of-another-version', SUGGEST + 'learned_words.rs', 'const HEADER: &str = "# AudioWhisper learned words, v1";',
     'const HEADER: &str = "# AudioWhisper learned words, v2";', 'stores'),
    ('kept-word-with-a-line-feed', SUGGEST + 'kept_words.rs', 'if is_blank(&key) || key.contains(&LINE_FEED) {',
     'if is_blank(&key) {', 'stores'),
    ('personal-completes-itself', SUGGEST + 'personal_words.rs',
     'entry.word.len() > typed.len() && starts_with_ignore_case(&entry.word, typed)',
     'entry.word.len() >= typed.len() && starts_with_ignore_case(&entry.word, typed)', 'stores'),
    ('region-after-a-hyphen-kept', SUGGEST + 'personal_words.rs',
     "Some(tag) => equals_ignore_case(before(before(tag, b'_'), b'-'), language),",
     "Some(tag) => equals_ignore_case(before(tag, b'_'), language),", 'stores'),
    ('empty-tag-one-language', SUGGEST + 'personal_words.rs', 'None | Some([]) => true,', 'None => true,', 'stores'),
    # Swipe: the bonus context gives, and the word list's frequencies.
    ('habit-weight', SUGGEST + 'glide_ranker.rs', 'pub const HABIT_WEIGHT: f32 = 0.45;',
     'pub const HABIT_WEIGHT: f32 = 0.46;', 'swipe'),
    ('ngram-step', SUGGEST + 'glide_ranker.rs', 'pub const NGRAM_BONUS_PER_STEP: f32 = 0.01;',
     'pub const NGRAM_BONUS_PER_STEP: f32 = 0.011;', 'swipe'),
    ('habit-counts-one-more', SUGGEST + 'glide_ranker.rs', 'let uses = 1.0 + count as f32;',
     'let uses = 2.0 + count as f32;', 'swipe'),
    ('cost-per-step-a-hair-more', SUGGEST + 'swipe_words.rs', 'pub const COST_PER_STEP: f64 = 0.007;',
     'pub const COST_PER_STEP: f64 = 0.0070001;', 'swipe'),
    ('common-from-one-lower', SUGGEST + 'swipe_words.rs', 'pub const COMMON: i32 = 170;', 'pub const COMMON: i32 = 169;',
     'swipe'),
    ('learned-probability', SUGGEST + 'swipe_words.rs', 'pub const LEARNED_PROBABILITY: i32 = 120;',
     'pub const LEARNED_PROBABILITY: i32 = 121;', 'swipe'),
    ('habit-weight-at-the-boundary', SUGGEST + 'glide_ranker.rs', 'pub const HABIT_WEIGHT: f32 = 0.45;',
     'pub const HABIT_WEIGHT: f32 = 0.46;', 'boundary-glide'),
    ('ngram-step-at-the-boundary', SUGGEST + 'glide_ranker.rs', 'pub const NGRAM_BONUS_PER_STEP: f32 = 0.01;',
     'pub const NGRAM_BONUS_PER_STEP: f32 = 0.011;', 'boundary-glide'),
]
