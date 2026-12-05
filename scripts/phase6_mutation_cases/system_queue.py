"""Speaker's system voice queue (SystemProgressMatchTest): the cases the frozen
ReferenceSystemQueue, declared inside that test, caught. No other script covers this code."""
QUEUE = 'lib/rust/crates/reader/src/play_queue.rs'
MODULE = ':app'
TARGETS = {
    'queue': ['*SystemProgressMatchTest'],
}
CASES = [
    ('queued-not-pending', QUEUE, 'self.speech.insert(id, true);', 'self.speech.insert(id, false);', 'queue'),
    ('queued-again-stays-started', QUEUE, 'self.speech.insert(id, true);',
     'self.speech.entry(id).or_insert(true);', 'queue'),
    ('key-from-the-whole-text', QUEUE, '&text[..split.unwrap_or(text.len())]', '&text[..]', 'queue'),
    ('negative-ids-ignored', QUEUE, 'if let Some(key) = key {', 'if let Some(key) = key.filter(|k| *k >= 0) {',
     'queue'),
    ('start-matches-twice', QUEUE, '.is_some_and(|pending| std::mem::replace(pending, false))',
     '.is_some_and(|pending| { *pending = false; true })', 'queue'),
    ('end-without-last', QUEUE, 'last() && self.speech.remove(&key).is_some()',
     '(last() || true) && self.speech.remove(&key).is_some()', 'queue'),
    ('last-anywhere-after-a-separator', QUEUE, 'text[i + 1..].iter().copied().eq(LAST.encode_utf16())',
     'text[i + 1..].ends_with(&LAST.encode_utf16().collect::<Vec<_>>())', 'queue'),
    ('ended-block-stays-queued', QUEUE, 'self.speech.remove(&key).is_some()', 'self.speech.contains_key(&key)',
     'queue'),
    ('stop-counts-nothing', QUEUE, 'result[speech::MATCHED] = self.speech.len() as i64;',
     'result[speech::MATCHED] = 0;', 'queue'),
    ('stop-keeps-the-unstarted', QUEUE, 'self.speech.clear();', 'self.speech.retain(|_, pending| *pending);',
     'queue'),
    ('state-clears-the-queue', QUEUE, 'speech::STATE => {}', 'speech::STATE => self.speech.clear(),', 'queue'),
    ('pending-counts-the-unstarted', QUEUE, 'result[speech::PENDING] = self.speech.len() as i64;',
     'result[speech::PENDING] = self.speech.values().filter(|p| **p).count() as i64;', 'queue'),
]
