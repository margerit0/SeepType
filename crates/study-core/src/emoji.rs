// SPDX-License-Identifier: GPL-3.0-or-later
use crate::Context;

#[path = "emoji_index.rs"]
mod index;

pub(crate) fn suggestions(context: &Context, schema: &str) -> &'static [&'static str] {
    if context.page != 0 || context.caret != context.input.len() {
        return &[];
    }
    // Rime leaves already selected Chinese text in the preedit. A whole-input
    // emoji candidate must never replace that selected portion of a sentence.
    if !context.preedit.chars().all(|ch| ch.is_ascii_lowercase() || matches!(ch, 'ü' | ' ' | '\'')) {
        return &[];
    }

    let table = match schema {
        "study" => index::FULL,
        "study_double_pinyin" => index::NATURAL,
        "study_flypy" => index::FLYPY,
        _ => return &[],
    };
    if !context.input.split('\'').all(|segment| {
        !segment.is_empty()
            && segment.bytes().all(|byte| byte.is_ascii_lowercase())
            && (schema == "study" || segment.len() % 2 == 0)
    }) {
        return &[];
    }

    // Index the complete key sequence. A name can span several words and may
    // have no Chinese candidate, and Rime can reformat zero-initial syllables.
    let input = context.input.replace('\'', "");
    let Ok(position) = table.binary_search_by_key(&input.as_str(), |&(code, _)| code) else {
        return &[];
    };
    table[position].1
}

#[cfg(test)]
mod tests {
    use super::*;

    fn composing(input: &str, preedit: &str) -> Context {
        Context {
            input: input.into(),
            preedit: preedit.into(),
            caret: input.len(),
            ..Context::default()
        }
    }

    #[test]
    fn matches_complete_spellings_in_each_schema() {
        for (schema, laugh, penguin, bee) in [
            ("study", "xiao'ku", "qi'e", "mifeng"),
            ("study_double_pinyin", "xcku", "qi'ee", "mifg"),
            ("study_flypy", "xnku", "qiee", "mifg"),
        ] {
            assert!(suggestions(&composing(laugh, "xiao ku"), schema).starts_with(&["😂", "🤣"]));
            assert_eq!(suggestions(&composing(penguin, "qi e"), schema).first(), Some(&"🐧"));
            assert_eq!(suggestions(&composing(bee, "mi feng"), schema).first(), Some(&"🐝"));
        }
        assert!(suggestions(&composing("xck", "xiao ku"), "study_double_pinyin").is_empty());
        assert!(suggestions(&composing("xiaok", "xiao ku"), "study").is_empty());
    }

    #[test]
    fn suggests_complete_sequences_without_a_chinese_candidate() {
        for (input, emoji) in [
            ("dianzanzhongdengfuse", "👍🏽"),
            ("nvchengxuyuan", "👩‍💻"),
            ("zhongguoguoqi", "🇨🇳"),
            ("jinghaojian", "#️⃣"),
        ] {
            assert!(suggestions(&composing(input, input), "study").contains(&emoji), "{input} should offer {emoji}");
        }
    }

    #[test]
    fn leaves_selected_segments_and_other_pages_alone() {
        assert!(suggestions(&composing("xiaoku", "笑 ku"), "study").is_empty());
        assert!(suggestions(&composing("xiao-ku", "xiao ku"), "study").is_empty());
        let mut context = composing("xiaoku", "xiao ku");
        context.page = 1;
        assert!(suggestions(&context, "study").is_empty());
        context.page = 0;
        context.caret = 4;
        assert!(suggestions(&context, "study").is_empty());
    }
}
