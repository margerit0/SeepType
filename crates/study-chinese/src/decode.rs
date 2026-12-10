// SPDX-License-Identifier: GPL-3.0-or-later
use crate::index::{ChineseIndex, Match, Scheme, Spellings};
use crate::vocabulary::{base_entry, Branch, EntryId, UserWords, Vocabulary};
use crate::PAGE_SIZE;
use std::{cmp::Ordering, collections::HashSet, sync::Arc};

#[cfg(test)]
mod tests;

const WORDS_PER_END: usize = 8;
const SENTENCES_PER_START: usize = 24;
const MAX_CANDIDATES: usize = 900;
const COMMON_WORD_WEIGHT: u32 = 100;

#[derive(Clone, Copy, Debug, Eq, Ord, PartialEq, PartialOrd)]
struct SyllableSpan {
    start: usize,
    end: usize,
    syllable: u16,
    quality: Match,
}

#[derive(Clone)]
struct WordMatch {
    branch: Branch,
    end: usize,
    penalty: i32,
    syllables: Arc<[SyllableSpan]>,
}

#[derive(Clone)]
struct Word {
    entry: EntryId,
    syllables: Arc<[SyllableSpan]>,
}

#[derive(Clone)]
struct Path {
    words: Vec<Word>,
    end: usize,
    score: i32,
}

impl Path {
    fn fully_spelled(&self) -> bool {
        self.words
            .iter()
            .flat_map(|word| word.syllables.iter())
            .all(|span| span.quality <= Match::Alias)
    }

    fn compare(&self, other: &Self) -> Ordering {
        other
            .score
            .cmp(&self.score)
            .then_with(|| other.end.cmp(&self.end))
            .then_with(|| self.words.len().cmp(&other.words.len()))
            .then_with(|| {
                self.words
                    .iter()
                    .map(|word| (word.entry, &word.syllables))
                    .cmp(other.words.iter().map(|word| (word.entry, &word.syllables)))
            })
    }

    fn extend(&self, suffix: &Path) -> Path {
        Path {
            end: suffix.end,
            score: self.score + suffix.score,
            words: self.words.iter().chain(&suffix.words).cloned().collect(),
        }
    }
}

pub(crate) struct Decoded {
    pub text: String,
    pub reading: String,
    pub end: usize,
    words: Vec<Word>,
    definition: Option<usize>,
}

impl Decoded {
    pub(crate) fn start(&self) -> usize {
        self.words[0].syllables[0].start
    }

    pub(crate) fn english<'a>(&self, index: &'a ChineseIndex) -> &'a str {
        self.definition
            .map_or("", |entry| index.entries[entry].english.as_str())
    }

    pub(crate) fn append_preedit(
        &self,
        index: &ChineseIndex,
        input: &str,
        caret: usize,
        output: &mut String,
    ) -> usize {
        let mut cursor = output.len();
        let mut last_end = self.start();
        let mut separated = true;
        for span in self.words.iter().flat_map(|word| word.syllables.iter()) {
            if !separated {
                output.push(' ');
            }
            let raw = &input[span.start..span.end];
            let keys = raw.trim_end_matches('\'');
            let spelling = &index.syllables[usize::from(span.syllable)];
            let display = if span.quality <= Match::Alias && spelling.contains('v') {
                std::borrow::Cow::Owned(spelling.replace('v', "ü"))
            } else if span.quality <= Match::Alias {
                std::borrow::Cow::Borrowed(spelling.as_str())
            } else {
                std::borrow::Cow::Borrowed(keys)
            };
            if caret >= span.start {
                // Map a caret inside a key pair to a safe position within the reading.
                let typed = (caret - span.start).min(keys.len());
                let shown = if typed == keys.len() {
                    display.len()
                } else {
                    display
                        .char_indices()
                        .nth(keys[..typed].chars().count())
                        .map_or(display.len(), |(pos, _)| pos)
                };
                cursor = output.len() + shown + (caret.min(span.end) - span.start - typed);
            }
            output.push_str(&display);
            output.push_str(&raw[keys.len()..]);
            last_end = span.end;
            separated = raw != keys;
        }
        if caret > last_end {
            cursor = output.len() + caret - last_end;
        }
        output.push_str(&input[last_end..]);
        cursor
    }
}

fn definition(index: &ChineseIndex, words: &[Word], text: &str) -> Option<usize> {
    if let [word] = words {
        return match word.entry {
            EntryId::Base(entry) => Some(entry),
            EntryId::User(_) => None,
        };
    }
    // A winning sentence path can have the same text and reading as a
    // dictionary phrase. Use its definition independently of segmentation.
    let syllables = words
        .iter()
        .flat_map(|w| w.syllables.iter())
        .map(|span| span.syllable);
    base_entry(index, syllables, text)
}

fn lattice(input: &str, start: usize, spellings: &Spellings) -> Vec<Vec<SyllableSpan>> {
    let mut result = vec![Vec::new(); input.len() + 1];
    for (offset, _) in input[start..].char_indices() {
        let start = start + offset;
        let mut code = String::new();
        for (offset, key) in input[start..].char_indices().take(spellings.max_code) {
            match key {
                'a'..='z' => code.push(key),
                'ü' => code.push('v'),
                _ => break,
            }
            let code_end = start + offset + key.len_utf8();
            if let Some(matches) = spellings.codes.get(&code) {
                // Consume following separators with the preceding syllable. No
                // spelling may cross one, and selection leaves a usable suffix.
                let end = input.len() - input[code_end..].trim_start_matches('\'').len();
                result[start].extend(
                    matches
                        .iter()
                        .filter(|spelling| {
                            spelling.quality != Match::Completion || code_end == input.len()
                        })
                        .map(|spelling| SyllableSpan {
                            start,
                            end,
                            syllable: spelling.syllable,
                            quality: spelling.quality,
                        }),
                );
            }
        }
    }
    result
}

fn lookup(index: &Vocabulary<'_>, lattice: &[Vec<SyllableSpan>], start: usize) -> Vec<WordMatch> {
    fn visit(
        index: &Vocabulary<'_>,
        lattice: &[Vec<SyllableSpan>],
        branch: Branch,
        end: usize,
        penalty: i32,
        path: &mut Vec<SyllableSpan>,
        matches: &mut Vec<WordMatch>,
    ) {
        if index.entries(branch).next().is_some() {
            matches.push(WordMatch {
                branch,
                end,
                penalty,
                syllables: Arc::from(path.as_slice()),
            });
        }
        for &span in &lattice[end] {
            if let Some(child) = index.child(branch, span.syllable) {
                let cost = match span.quality {
                    Match::Exact => 0,
                    Match::Alias => 12,
                    Match::Initial => 72,
                    Match::Completion => 80,
                };
                path.push(span);
                visit(
                    index,
                    lattice,
                    child,
                    span.end,
                    penalty + cost,
                    path,
                    matches,
                );
                path.pop();
            }
        }
    }

    let mut matches = Vec::new();
    visit(
        index,
        lattice,
        index.root(),
        start,
        0,
        &mut Vec::new(),
        &mut matches,
    );
    matches
}

fn word_paths<'a>(
    index: &'a Vocabulary<'_>,
    matches: &'a [WordMatch],
    limit: usize,
) -> impl Iterator<Item = Path> + 'a {
    matches.iter().flat_map(move |hit| {
        index.entries(hit.branch).take(limit).map(move |entry| {
            // Approximate log weight with integers. The per-word cost avoids
            // creating a sentence by piling up high-frequency single characters.
            let (row, boost) = index.entry(entry);
            let weight = row.weight;
            let exponent = weight.ilog2();
            let fraction = (u64::from(weight) * 8 >> exponent) as i32 - 8;
            Path {
                end: hit.end,
                score: exponent as i32 * 8 + fraction - 200 - hit.penalty + boost,
                words: vec![Word {
                    entry,
                    syllables: Arc::clone(&hit.syllables),
                }],
            }
        })
    })
}

fn sentences(
    index: &Vocabulary<'_>,
    lattice: &[Vec<SyllableSpan>],
    start: usize,
    first_words: &[WordMatch],
) -> Vec<Path> {
    let end = lattice.len() - 1;
    let mut suffixes = vec![Vec::<Path>::new(); end + 1];
    // Only search continuations reachable from a dictionary word.
    let mut reachable = vec![false; end + 1];
    let mut hits = vec![Vec::new(); end];
    for word in first_words {
        reachable[word.end] = true;
    }
    for pos in start + 1..end {
        if reachable[pos] {
            hits[pos] = lookup(index, lattice, pos);
            for word in &hits[pos] {
                reachable[word.end] = true;
            }
        }
    }
    if !reachable[end] {
        return Vec::new();
    }

    for pos in (start..end).rev() {
        let matches = if pos == start {
            first_words
        } else {
            &hits[pos]
        };
        let limit = if index.user.active() {
            usize::MAX
        } else {
            WORDS_PER_END
        };
        let mut words: Vec<_> = word_paths(index, matches, limit)
            .filter(|path| {
                if path.end == end {
                    pos != start
                } else {
                    !suffixes[path.end].is_empty()
                }
            })
            .collect();
        words.sort_unstable_by(|a, b| a.end.cmp(&b.end).then_with(|| a.compare(b)));
        let mut paths = Vec::new();
        for group in words.chunk_by(|a, b| a.end == b.end) {
            for word in group.iter().take(WORDS_PER_END) {
                if word.end == end {
                    paths.push(word.clone());
                } else {
                    paths.extend(suffixes[word.end].iter().map(|suffix| word.extend(suffix)));
                }
            }
        }
        if paths.len() > SENTENCES_PER_START {
            paths.select_nth_unstable_by(SENTENCES_PER_START, Path::compare);
            paths.truncate(SENTENCES_PER_START);
        }
        suffixes[pos] = paths;
    }
    std::mem::take(&mut suffixes[start])
}

fn prioritize_complete_double_pinyin(paths: &mut [Path], vocabulary: &Vocabulary<'_>, end: usize) {
    let has_common_word = paths.iter().any(|path| {
        let (entry, boost) = vocabulary.entry(path.words[0].entry);
        path.end == end && path.fully_spelled() && (entry.weight >= COMMON_WORD_WEIGHT || boost > 0)
    });
    let priority = |path: &Path| {
        let word = &path.words[0];
        let (entry, boost) = vocabulary.entry(word.entry);
        match (path.end == end, path.fully_spelled()) {
            (true, true) if has_common_word && entry.weight < COMMON_WORD_WEIGHT && boost == 0 => 3,
            (true, true) => 0,
            // Only a learned whole entry can promote an alternate split.
            (true, false) if boost > 0 && word.syllables.len() > 1 => 1,
            (false, true) => 2,
            _ => 4,
        }
    };
    paths.sort_unstable_by(|a, b| priority(a).cmp(&priority(b)).then_with(|| a.compare(b)));

    // Let exact prefixes fill the first page, then offer the rare homophones
    // before the remaining prefixes and ambiguous spellings.
    let preferred = paths.partition_point(|path| priority(path) <= 1);
    let rare_start = paths.partition_point(|path| priority(path) <= 2);
    let rare_end = paths.partition_point(|path| priority(path) <= 3);
    let insert = preferred.max(PAGE_SIZE.min(rare_start));
    paths[insert..rare_end].rotate_left(rare_start - insert);
}

pub(crate) fn decode(
    index: &ChineseIndex,
    user: &UserWords,
    schema: Scheme,
    input: &str,
    start: usize,
) -> Vec<Decoded> {
    if start == input.len() {
        return Vec::new();
    }
    let lattice = lattice(input, start, index.spellings(schema));
    let vocabulary = Vocabulary { base: index, user };
    let first_words = lookup(&vocabulary, &lattice, start);
    let mut inferred = sentences(&vocabulary, &lattice, start, &first_words);
    inferred.sort_unstable_by(Path::compare);
    let mut paths: Vec<_> = word_paths(&vocabulary, &first_words, usize::MAX).collect();
    if schema != Scheme::Full
        && paths.iter().any(|path| path.end == input.len() && path.fully_spelled())
    {
        prioritize_complete_double_pinyin(&mut paths, &vocabulary, input.len());
    } else {
        // Keep a sentence proposal easy to reach when the entire double-pinyin
        // input has no fully spelled dictionary match, or in full pinyin.
        let key_count = |span: &SyllableSpan| {
            input[span.start..span.end]
                .trim_end_matches('\'')
                .chars()
                .count()
        };
        let has_spelled_sentence = inferred.first().is_some_and(Path::fully_spelled);
        let priority = |path: &Path| match (path.end == input.len(), path.fully_spelled()) {
            (true, true) => 0,
            // Prefer a two-syllable word with a full leading pair to a
            // sentence assembled from ambiguous initials.
            (true, false)
                if schema != Scheme::Full
                    && matches!(path.words[0].syllables.as_ref(), [first, last]
                        if first.quality <= Match::Alias && key_count(first) == 2 && key_count(last) == 1) =>
            {
                1
            }
            (false, true) if has_spelled_sentence => 2,
            (true, false) => 3,
            (false, true) => 4,
            (false, false) => 5,
        };
        paths.sort_unstable_by(|a, b| priority(a).cmp(&priority(b)).then_with(|| a.compare(b)));
        if !inferred.is_empty() {
            let next = paths.partition_point(|path| priority(path) <= 1);
            paths.insert(next, inferred.remove(0));
        }
    }
    paths.extend(inferred);

    let mut seen = HashSet::new();
    let mut candidates = Vec::<Decoded>::new();
    let mut covered = vec![false; input.len() + 1];
    let mut overflow_prefixes = Vec::new();
    for path in paths {
        if candidates.len() == MAX_CANDIDATES && (path.end == input.len() || covered[path.end]) {
            continue;
        }
        let text: String = path
            .words
            .iter()
            .map(|w| vocabulary.entry(w.entry).0.word.as_str())
            .collect();
        let reading = path
            .words
            .iter()
            .flat_map(|w| w.syllables.iter())
            .map(|span| index.syllables[usize::from(span.syllable)].as_str())
            .collect::<Vec<_>>()
            .join(" ");
        // Keep homophones, alternate readings and alternate consumption
        // boundaries. Equivalent visible candidates retain the winning path.
        if !seen.insert((text.clone(), reading.clone(), path.end)) {
            continue;
        }
        let definition = definition(index, &path.words, &text);
        let candidate = Decoded {
            text,
            reading,
            end: path.end,
            words: path.words,
            definition,
        };
        covered[path.end] = true;
        if candidates.len() < MAX_CANDIDATES {
            candidates.push(candidate);
        } else {
            overflow_prefixes.push(candidate);
        }
    }
    // Retain a path for every reachable prefix even when full matches fill
    // the menu. Remove the lowest-ranked candidates with redundant coverage.
    if !overflow_prefixes.is_empty() {
        let mut counts = vec![0; input.len() + 1];
        for candidate in &candidates {
            counts[candidate.end] += 1;
        }
        let mut remaining = overflow_prefixes.len();
        candidates.reverse();
        candidates.retain(|candidate| {
            let count = &mut counts[candidate.end];
            if remaining == 0 || *count == 1 {
                return true;
            }
            *count -= 1;
            remaining -= 1;
            false
        });
        candidates.reverse();
        candidates.extend(overflow_prefixes);
    }
    candidates
}
