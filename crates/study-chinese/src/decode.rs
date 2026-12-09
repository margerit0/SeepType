// SPDX-License-Identifier: GPL-3.0-or-later
use crate::index::{ChineseIndex, Match, Scheme, Spellings};
use std::{cmp::Ordering, collections::HashSet, sync::Arc};

const WORDS_PER_END: usize = 8;
const SENTENCES_PER_START: usize = 24;
const MAX_CANDIDATES: usize = 900;

#[derive(Clone, Copy, Debug, Eq, Ord, PartialEq, PartialOrd)]
struct SyllableSpan {
    start: usize,
    end: usize,
    syllable: u16,
    quality: Match,
}

#[derive(Clone)]
struct WordMatch {
    node: usize,
    end: usize,
    penalty: i32,
    syllables: Arc<[SyllableSpan]>,
}

#[derive(Clone)]
pub(crate) struct Word {
    entry: usize,
    syllables: Arc<[SyllableSpan]>,
}

#[derive(Clone)]
struct Path {
    words: Vec<Word>,
    end: usize,
    score: i32,
}

impl Path {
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
}

fn definition(index: &ChineseIndex, words: &[Word], text: &str) -> Option<usize> {
    if let [word] = words {
        return Some(word.entry);
    }
    // A winning sentence path can have the same text and reading as a
    // dictionary phrase. Use its definition independently of segmentation.
    let node = words
        .iter()
        .flat_map(|w| w.syllables.iter())
        .try_fold(0, |node, span| index.child(node, span.syllable))?;
    index.nodes[node]
        .entries
        .clone()
        .find(|&entry| index.entries[entry].word == text)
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

fn lookup(index: &ChineseIndex, lattice: &[Vec<SyllableSpan>], start: usize) -> Vec<WordMatch> {
    fn visit(
        index: &ChineseIndex,
        lattice: &[Vec<SyllableSpan>],
        node: usize,
        end: usize,
        penalty: i32,
        path: &mut Vec<SyllableSpan>,
        matches: &mut Vec<WordMatch>,
    ) {
        if !index.nodes[node].entries.is_empty() {
            matches.push(WordMatch {
                node,
                end,
                penalty,
                syllables: Arc::from(path.as_slice()),
            });
        }
        for &span in &lattice[end] {
            if let Some(child) = index.child(node, span.syllable) {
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
    visit(index, lattice, 0, start, 0, &mut Vec::new(), &mut matches);
    matches
}

fn word_paths<'a>(
    index: &'a ChineseIndex,
    matches: &'a [WordMatch],
    limit: usize,
) -> impl Iterator<Item = Path> + 'a {
    matches.iter().flat_map(move |hit| {
        index.nodes[hit.node]
            .entries
            .clone()
            .take(limit)
            .map(move |entry| {
                // Approximate log weight with integers. The per-word cost avoids
                // creating a sentence by piling up high-frequency single characters.
                let weight = index.entries[entry].weight;
                let exponent = weight.ilog2();
                let fraction = (u64::from(weight) * 8 >> exponent) as i32 - 8;
                Path {
                    end: hit.end,
                    score: exponent as i32 * 8 + fraction - 200 - hit.penalty,
                    words: vec![Word {
                        entry,
                        syllables: Arc::clone(&hit.syllables),
                    }],
                }
            })
    })
}

fn sentences(
    index: &ChineseIndex,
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
        let mut words: Vec<_> = word_paths(index, matches, WORDS_PER_END)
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

pub(crate) fn decode(
    index: &ChineseIndex,
    schema: Scheme,
    input: &str,
    start: usize,
) -> Vec<Decoded> {
    if start == input.len() {
        return Vec::new();
    }
    let lattice = lattice(input, start, index.spellings(schema));
    let first_words = lookup(index, &lattice, start);
    let mut paths: Vec<_> = word_paths(index, &first_words, usize::MAX).collect();
    paths.extend(sentences(index, &lattice, start, &first_words));
    paths.sort_unstable_by(|a, b| {
        (b.end == input.len())
            .cmp(&(a.end == input.len()))
            .then_with(|| a.compare(b))
    });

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
            .map(|w| index.entries[w.entry].word.as_str())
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
