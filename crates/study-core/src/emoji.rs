// SPDX-License-Identifier: GPL-3.0-or-later
use crate::Context;

pub(crate) fn suggestions(context: &Context, schema: &str) -> &'static [&'static str] {
    if context.page != 0 || context.caret != context.input.len() || context.candidates.is_empty() {
        return &[];
    }
    // Rime leaves already selected Chinese text in the preedit. A whole-input
    // emoji candidate must never replace that selected portion of a sentence.
    if !context.preedit.chars().all(|ch| ch.is_ascii_lowercase() || matches!(ch, 'ü' | ' ' | '\'')) {
        return &[];
    }

    let letters = context.input.bytes().filter(u8::is_ascii_lowercase).count();
    let pinyin: String = if schema == "study" {
        // Full Pinyin uses the typed letters. Rime may display a completion.
        context.input.chars().filter(char::is_ascii_lowercase).collect()
    } else {
        // Rime expands each double-pinyin syllable in the preedit. Require two
        // keys per syllable so initials and incomplete codes do not offer emoji.
        let syllables = context.preedit.split([' ', '\'']).filter(|part| !part.is_empty());
        if letters != syllables.clone().count() * 2 {
            return &[];
        }
        syllables.collect()
    };
    match pinyin.as_str() {
        "xiao" | "kaixin" | "gaoxing" => &["😄"],
        "weixiao" => &["😊"],
        "daxiao" | "xiaoku" | "xiaosile" => &["😂", "🤣"],
        "ku" | "kuqi" | "liulei" | "shangxin" => &["😢"],
        "daku" => &["😭"],
        "shengqi" | "fennu" => &["😠"],
        "jingya" | "chijing" => &["😮"],
        "haixiu" | "lianhong" => &["😳"],
        "wulian" | "wuyu" => &["🤦"],
        "sikao" | "xiangyixiang" => &["🤔"],
        "kunle" | "shuijiao" | "wanan" => &["😴"],
        "qinwen" => &["😘"],
        "baobao" | "yongbao" => &["🤗"],
        "aixin" | "hongxin" | "aini" => &["❤️"],
        "xinsui" => &["💔"],
        "dianzan" | "bangbangda" => &["👍"],
        "guzhang" | "paishou" => &["👏"],
        "jiayou" => &["💪"],
        "woshou" => &["🤝"],
        "qingzhu" | "gongxi" => &["🎉"],
        "shengri" | "shengrikuaile" | "dangao" => &["🎂"],
        "liwu" => &["🎁"],
        "huo" | "huoyan" => &["🔥"],
        "taiyang" | "qingtian" => &["☀️"],
        "yueliang" => &["🌙"],
        "xingxing" => &["⭐"],
        "xiayu" | "yusan" => &["☔"],
        "caihong" => &["🌈"],
        "xuehua" | "xiaxue" => &["❄️"],
        "meigui" | "meiguihua" => &["🌹"],
        "maomi" | "xiaomao" => &["🐱"],
        "gougou" | "xiaogou" => &["🐶"],
        "xiongmao" => &["🐼"],
        "tuzi" | "xiaotuzi" => &["🐰"],
        "kafei" => &["☕"],
        "hejiu" | "pijiu" => &["🍺"],
        "naicha" | "zhenzhunaicha" => &["🧋"],
        "pisa" => &["🍕"],
        "xigua" => &["🍉"],
        "pingguo" => &["🍎"],
        "paobu" => &["🏃"],
        "zuqiu" => &["⚽"],
        "lanqiu" => &["🏀"],
        "feiji" => &["✈️"],
        "shouji" => &["📱"],
        "zhaoxiang" | "paizhao" | "xiangji" => &["📷"],
        "yinyue" => &["🎵"],
        "youxi" => &["🎮"],
        _ => &[],
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::Candidate;

    fn composing(input: &str, preedit: &str) -> Context {
        Context { input: input.into(), preedit: preedit.into(), caret: input.len(),
            candidates: vec![Candidate { chinese: "笑哭".into(), english: String::new() }],
            ..Context::default() }
    }

    #[test]
    fn matches_complete_spellings_in_each_schema() {
        for (schema, input) in [("study", "xiao'ku"), ("study_double_pinyin", "xcku"), ("study_flypy", "xnku")] {
            assert_eq!(suggestions(&composing(input, "xiao ku"), schema), ["😂", "🤣"]);
        }
        assert!(suggestions(&composing("xck", "xiao ku"), "study_double_pinyin").is_empty());
        assert!(suggestions(&composing("xiaok", "xiao ku"), "study").is_empty());
    }

    #[test]
    fn leaves_selected_segments_and_other_pages_alone() {
        assert!(suggestions(&composing("xiaoku", "笑 ku"), "study").is_empty());
        let mut context = composing("xiaoku", "xiao ku");
        context.page = 1;
        assert!(suggestions(&context, "study").is_empty());
        context.page = 0;
        context.caret = 4;
        assert!(suggestions(&context, "study").is_empty());
    }
}
