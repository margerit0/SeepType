// SPDX-License-Identifier: GPL-3.0-or-later
//! Read the bytewise-comparator LevelDB format produced by the Android build.

use crate::{invalid, sha256, Failure};
use sha2::{Digest, Sha256};
use std::cmp::Ordering;
use std::collections::{BTreeMap, BTreeSet};
use std::fs;
use std::path::Path;

type Result<T> = std::result::Result<T, Failure>;
type Rows = BTreeMap<Vec<u8>, (u64, Option<Vec<u8>>)>;

const LOG_BLOCK: usize = 32768;
const MAX_SEQUENCE: u64 = (1 << 56) - 1;
const TABLE_MAGIC: u64 = 0xdb4775248b80fb57;

fn take<'a>(input: &mut &'a [u8], length: usize) -> Result<&'a [u8]> {
    let (value, rest) = input
        .split_at_checked(length)
        .ok_or_else(|| invalid("truncated-field"))?;
    *input = rest;
    Ok(value)
}

fn varint(input: &mut &[u8]) -> Result<u64> {
    let mut value = 0;
    for shift in (0..64).step_by(7) {
        let byte = take(input, 1)?[0];
        if shift == 63 && byte > 1 {
            break;
        }
        value |= u64::from(byte & 0x7f) << shift;
        if byte < 128 {
            return Ok(value);
        }
    }
    Err(invalid("invalid-varint"))
}

fn length(input: &mut &[u8]) -> Result<usize> {
    let length = u32::try_from(varint(input)?).map_err(|_| invalid("invalid-length"))?;
    Ok(length as usize)
}

fn prefixed<'a>(input: &mut &'a [u8]) -> Result<&'a [u8]> {
    let size = length(input)?;
    take(input, size)
}

fn fixed32(bytes: &[u8]) -> u32 {
    u32::from_le_bytes(bytes.try_into().expect("fixed32 slice"))
}

fn fixed64(bytes: &[u8]) -> u64 {
    u64::from_le_bytes(bytes.try_into().expect("fixed64 slice"))
}

const fn crc_table() -> [u32; 256] {
    let mut table = [0; 256];
    let mut index = 0;
    while index < 256 {
        let mut crc = index as u32;
        let mut bit = 0;
        while bit < 8 {
            crc = (crc >> 1) ^ (0x82f63b78 & 0u32.wrapping_sub(crc & 1));
            bit += 1;
        }
        table[index] = crc;
        index += 1;
    }
    table
}

const CRC_TABLE: [u32; 256] = crc_table();

fn masked_crc(parts: &[&[u8]]) -> u32 {
    let mut crc = u32::MAX;
    for byte in parts.iter().flat_map(|part| part.iter()) {
        crc = CRC_TABLE[((crc as u8) ^ byte) as usize] ^ (crc >> 8);
    }
    (!crc).rotate_right(15).wrapping_add(0xa282ead8)
}

fn visit_log(data: &[u8], mut visit: impl FnMut(&[u8]) -> Result<()>) -> Result<()> {
    let mut fragments: Option<Vec<u8>> = None;
    let blocks = data.chunks(LOG_BLOCK);
    let count = blocks.len();
    for (index, mut block) in blocks.enumerate() {
        let last = index + 1 == count;
        let absent_bytes = LOG_BLOCK - block.len();
        while block.len() >= 7 {
            let header = take(&mut block, 7)?;
            let size = u16::from_le_bytes([header[4], header[5]]) as usize;
            let kind = header[6];
            if header == [0; 7] && block.iter().all(|byte| *byte == 0) {
                if fragments.is_some() && !last {
                    return Err(invalid("missing-log-fragment"));
                }
                block = &[];
                break;
            }
            if size > block.len() {
                // A short final block can contain the header of a torn record.
                if last && size <= block.len() + absent_bytes && (1..=4).contains(&kind) {
                    return Ok(());
                }
                return Err(invalid("invalid-log-length"));
            }
            let payload = take(&mut block, size)?;
            if fixed32(&header[..4]) != masked_crc(&[&header[6..], payload]) {
                return Err(invalid("log-checksum"));
            }
            match (kind, &mut fragments) {
                (1, None) => visit(payload)?,
                (2, None) => fragments = Some(payload.to_vec()),
                (3, Some(buffer)) => buffer.extend_from_slice(payload),
                (4, Some(buffer)) => {
                    buffer.extend_from_slice(payload);
                    visit(buffer)?;
                    fragments = None;
                }
                _ => return Err(invalid("invalid-log-fragments")),
            }
        }
        if !last && block.iter().any(|byte| *byte != 0) {
            return Err(invalid("invalid-log-padding"));
        }
    }
    // An unterminated record at EOF has never committed.
    Ok(())
}

#[derive(Default)]
struct Version {
    log: Option<u64>,
    previous_log: u64,
    next_file: Option<u64>,
    last_sequence: Option<u64>,
    tables: BTreeMap<(usize, u64), Table>,
}

struct Table {
    size: u64,
    smallest: Vec<u8>,
    largest: Vec<u8>,
}

fn level(input: &mut &[u8]) -> Result<usize> {
    let number = length(input)?;
    if number >= 7 {
        return Err(invalid("invalid-table-level"));
    }
    Ok(number)
}

impl Version {
    fn apply(&mut self, mut edit: &[u8]) -> Result<()> {
        let mut deletes = Vec::new();
        let mut additions = BTreeMap::new();
        while !edit.is_empty() {
            match varint(&mut edit)? {
                1 => {
                    if prefixed(&mut edit)? != b"leveldb.BytewiseComparator" {
                        return Err(invalid("unsupported-comparator"));
                    }
                }
                2 => self.log = Some(varint(&mut edit)?),
                3 => self.next_file = Some(varint(&mut edit)?),
                4 => {
                    let sequence = varint(&mut edit)?;
                    if sequence > MAX_SEQUENCE {
                        return Err(invalid("invalid-manifest-sequence"));
                    }
                    self.last_sequence = Some(sequence);
                }
                5 => {
                    level(&mut edit)?;
                    internal_key(prefixed(&mut edit)?)?;
                }
                6 => deletes.push((level(&mut edit)?, varint(&mut edit)?)),
                7 => {
                    let key = (level(&mut edit)?, varint(&mut edit)?);
                    let table = Table {
                        size: varint(&mut edit)?,
                        smallest: prefixed(&mut edit)?.to_vec(),
                        largest: prefixed(&mut edit)?.to_vec(),
                    };
                    if compare_keys(&table.smallest, &table.largest)? == Ordering::Greater
                        || additions.insert(key, table).is_some()
                    {
                        return Err(invalid("invalid-table-metadata"));
                    }
                }
                9 => self.previous_log = varint(&mut edit)?,
                _ => return Err(invalid("unknown-manifest-tag")),
            }
        }
        for key in deletes {
            self.tables.remove(&key);
        }
        self.tables.extend(additions);
        Ok(())
    }
}

fn internal_key(bytes: &[u8]) -> Result<(&[u8], u64, u8)> {
    if bytes.len() < 8 {
        return Err(invalid("short-internal-key"));
    }
    let (key, tag) = bytes.split_at(bytes.len() - 8);
    let tag = fixed64(tag);
    let kind = tag as u8;
    if kind > 1 {
        return Err(invalid("invalid-entry-kind"));
    }
    Ok((key, tag >> 8, kind))
}

fn compare_keys(left: &[u8], right: &[u8]) -> Result<Ordering> {
    let (left, left_seq, left_kind) = internal_key(left)?;
    let (right, right_seq, right_kind) = internal_key(right)?;
    Ok(left
        .cmp(right)
        .then_with(|| (right_seq, right_kind).cmp(&(left_seq, left_kind))))
}

fn record(rows: &mut Rows, key: &[u8], sequence: u64, value: Option<&[u8]>) -> Result<()> {
    if let Some((existing, stored)) = rows.get(key) {
        if *existing > sequence || (*existing == sequence && stored.as_deref() == value) {
            return Ok(());
        }
        if *existing == sequence {
            return Err(invalid("conflicting-sequence"));
        }
    }
    rows.insert(key.to_vec(), (sequence, value.map(<[u8]>::to_vec)));
    Ok(())
}

fn apply_batch(mut batch: &[u8], rows: &mut Rows) -> Result<()> {
    let sequence = fixed64(take(&mut batch, 8)?);
    let count = fixed32(take(&mut batch, 4)?);
    if sequence
        .checked_add(u64::from(count.saturating_sub(1)))
        .is_none_or(|last| last > MAX_SEQUENCE)
    {
        return Err(invalid("invalid-batch-sequence"));
    }
    // The full CRC-checked logical record is already assembled. Parse the
    // entire batch before applying any update.
    let mut operations = Vec::new();
    for _ in 0..count {
        let kind = take(&mut batch, 1)?[0];
        let key = prefixed(&mut batch)?;
        let value = match kind {
            0 => None,
            1 => Some(prefixed(&mut batch)?),
            _ => return Err(invalid("invalid-batch-kind")),
        };
        operations.push((key, value));
    }
    if !batch.is_empty() {
        return Err(invalid("invalid-batch-count"));
    }
    for (index, (key, value)) in operations.into_iter().enumerate() {
        record(rows, key, sequence + index as u64, value)?;
    }
    Ok(())
}

struct Handle {
    offset: usize,
    size: usize,
}

impl Handle {
    fn parse(input: &mut &[u8]) -> Result<Self> {
        let dimension = |value| usize::try_from(value).map_err(|_| invalid("invalid-block-handle"));
        Ok(Self {
            offset: dimension(varint(input)?)?,
            size: dimension(varint(input)?)?,
        })
    }

    fn end(&self) -> Result<usize> {
        self.offset
            .checked_add(self.size)
            .and_then(|end| end.checked_add(5))
            .ok_or_else(|| invalid("invalid-block-handle"))
    }

    fn payload<'a>(&self, data: &'a [u8]) -> Result<&'a [u8]> {
        let block = data
            .get(self.offset..self.end()?)
            .ok_or_else(|| invalid("block-out-of-bounds"))?;
        let (payload, trailer) = block.split_at(self.size);
        if fixed32(&trailer[1..]) != masked_crc(&[payload, &trailer[..1]]) {
            return Err(invalid("table-checksum"));
        }
        match trailer[0] {
            0 => Ok(payload),
            // Both pinned Android ABIs build LevelDB with HAVE_SNAPPY=0.
            _ => Err(Failure::UnsupportedCompression),
        }
    }
}

fn visit_block(data: &[u8], mut visit: impl FnMut(&[u8], &[u8]) -> Result<()>) -> Result<()> {
    let prefix = data
        .get(..data.len().saturating_sub(4))
        .filter(|_| data.len() >= 4)
        .ok_or_else(|| invalid("short-table-block"))?;
    let count = fixed32(&data[prefix.len()..]) as usize;
    let array_bytes = count
        .checked_mul(4)
        .filter(|n| *n <= prefix.len() && *n != 0)
        .ok_or_else(|| invalid("invalid-block-restarts"))?;
    let (mut entries, array) = prefix.split_at(prefix.len() - array_bytes);
    let entries_size = entries.len();
    let mut restarts = array
        .chunks_exact(4)
        .map(|offset| fixed32(offset) as usize)
        .peekable();
    if restarts.peek() != Some(&0) {
        return Err(invalid("invalid-block-restart"));
    }
    if entries.is_empty() && count == 1 {
        return Ok(());
    }
    let mut key = Vec::new();
    while !entries.is_empty() {
        let offset = entries_size - entries.len();
        let shared = length(&mut entries)?;
        let unshared = length(&mut entries)?;
        let value_size = length(&mut entries)?;
        if restarts.peek() == Some(&offset) {
            if shared != 0 {
                return Err(invalid("invalid-block-restart"));
            }
            restarts.next();
        }
        if shared > key.len() {
            return Err(invalid("invalid-key-prefix"));
        }
        key.truncate(shared);
        key.extend_from_slice(take(&mut entries, unshared)?);
        visit(&key, take(&mut entries, value_size)?)?;
    }
    if restarts.next().is_some() {
        return Err(invalid("invalid-block-restart"));
    }
    Ok(())
}

fn read_table(bytes: &[u8], table: &Table, last_sequence: u64, rows: &mut Rows) -> Result<()> {
    if bytes.len() as u64 != table.size || bytes.len() < 48 {
        return Err(invalid("invalid-table-size"));
    }
    let (data, footer) = bytes.split_at(bytes.len() - 48);
    if fixed64(&footer[40..]) != TABLE_MAGIC {
        return Err(invalid("invalid-table-magic"));
    }
    let mut handles = &footer[..40];
    let meta = Handle::parse(&mut handles)?;
    let index = Handle::parse(&mut handles)?;
    if meta.end()? != index.offset || index.end()? != data.len() || handles.iter().any(|b| *b != 0)
    {
        return Err(invalid("invalid-table-footer"));
    }
    visit_block(meta.payload(data)?, |_, _| Ok(()))?;
    let mut previous_end = 0;
    let mut last_key: Option<Vec<u8>> = None;
    visit_block(index.payload(data)?, |index_key, mut block_ref| {
        let handle = Handle::parse(&mut block_ref)?;
        if !block_ref.is_empty() || handle.offset != previous_end || handle.end()? > meta.offset {
            return Err(invalid("invalid-index-block-handle"));
        }
        previous_end = handle.end()?;
        visit_block(handle.payload(data)?, |internal, value| {
            let (key, sequence, kind) = internal_key(internal)?;
            if sequence > last_sequence || (kind == 0 && !value.is_empty()) {
                return Err(invalid("invalid-table-entry"));
            }
            if let Some(previous) = &last_key {
                if compare_keys(previous, internal)? != Ordering::Less {
                    return Err(invalid("out-of-order-table"));
                }
            } else if internal != table.smallest {
                return Err(invalid("invalid-table-smallest"));
            }
            last_key = Some(internal.to_vec());
            record(rows, key, sequence, (kind == 1).then_some(value))
        })?;
        let last = last_key
            .as_deref()
            .ok_or_else(|| invalid("empty-table-block"))?;
        if compare_keys(last, index_key)? == Ordering::Greater {
            return Err(invalid("invalid-index-key"));
        }
        Ok(())
    })?;
    if last_key.as_deref() != Some(table.largest.as_slice()) {
        return Err(invalid("invalid-table-largest"));
    }
    Ok(())
}

fn read_file(root: &Path, name: &str, digest: &mut Sha256) -> Result<Vec<u8>> {
    let path = root.join(name);
    if !fs::symlink_metadata(&path)?.is_file() {
        return Err(invalid("legacy-file-not-regular"));
    }
    let bytes = fs::read(path)?;
    digest.update((name.len() as u64).to_le_bytes());
    digest.update(name);
    digest.update(sha256(&bytes));
    Ok(bytes)
}

fn view(root: &Path, mut rows: Option<&mut Rows>) -> Result<[u8; 32]> {
    if !fs::symlink_metadata(root)?.is_dir() {
        return Err(invalid("legacy-path-not-directory"));
    }
    let mut digest = Sha256::new();
    let current = read_file(root, "CURRENT", &mut digest)?;
    let manifest = std::str::from_utf8(&current)
        .ok()
        .and_then(|current| current.strip_suffix('\n'))
        .filter(|name| {
            name.strip_prefix("MANIFEST-").is_some_and(|suffix| {
                !suffix.is_empty() && suffix.bytes().all(|byte| byte.is_ascii_digit())
            })
        })
        .ok_or_else(|| invalid("invalid-current"))?;
    let mut version = Version::default();
    visit_log(&read_file(root, manifest, &mut digest)?, |edit| {
        version.apply(edit)
    })?;
    let active_log = version.log.ok_or_else(|| invalid("missing-manifest-log"))?;
    let last_sequence = version
        .last_sequence
        .ok_or_else(|| invalid("missing-manifest-sequence"))?;
    if version.next_file.is_none() {
        return Err(invalid("missing-manifest-next-file"));
    }
    let mut visited = BTreeSet::new();
    for ((_, number), table) in version.tables {
        if !visited.insert(number) {
            return Err(invalid("duplicate-live-table"));
        }
        let name = format!("{number:06}.ldb");
        let name = match fs::symlink_metadata(root.join(&name)) {
            Err(error) if error.kind() == std::io::ErrorKind::NotFound => {
                format!("{number:06}.sst")
            }
            _ => name,
        };
        let bytes = read_file(root, &name, &mut digest)?;
        if let Some(rows) = rows.as_deref_mut() {
            read_table(&bytes, &table, last_sequence, rows)?;
        }
    }
    let mut logs = BTreeSet::new();
    for file in fs::read_dir(root)? {
        let name = file?.file_name();
        if let Some(number) = name
            .to_str()
            .and_then(|s| s.strip_suffix(".log"))
            .and_then(|s| s.parse::<u64>().ok())
        {
            if number >= active_log || number == version.previous_log {
                logs.insert(number);
            }
        }
    }
    for required in [active_log, version.previous_log] {
        if required != 0 && !logs.contains(&required) {
            return Err(invalid("missing-required-log"));
        }
    }
    for number in logs {
        let wal = read_file(root, &format!("{number:06}.log"), &mut digest)?;
        if let Some(rows) = rows.as_deref_mut() {
            visit_log(&wal, |batch| apply_batch(batch, rows))?;
        }
    }
    Ok(digest.finalize().into())
}

pub(crate) fn read(root: &Path) -> Result<([u8; 32], BTreeMap<Vec<u8>, Vec<u8>>)> {
    let mut rows = Rows::new();
    let fingerprint = view(root, Some(&mut rows))?;
    if view(root, None)? != fingerprint {
        return Err(Failure::SourceChanged);
    }
    Ok((
        fingerprint,
        rows.into_iter()
            .filter_map(|(key, (_, value))| value.map(|value| (key, value)))
            .collect(),
    ))
}

#[cfg(test)]
pub(crate) mod tests {
    use super::*;

    fn log_record(kind: u8, payload: &[u8]) -> Vec<u8> {
        let mut bytes = masked_crc(&[&[kind], payload]).to_le_bytes().to_vec();
        bytes.extend_from_slice(&(payload.len() as u16).to_le_bytes());
        bytes.push(kind);
        bytes.extend_from_slice(payload);
        bytes
    }

    fn batch(rows: &[(&str, &str)]) -> Vec<u8> {
        let mut bytes = 1u64.to_le_bytes().to_vec();
        bytes.extend_from_slice(&(rows.len() as u32).to_le_bytes());
        for (key, value) in rows {
            assert!(key.len() < 128 && value.len() < 128);
            bytes.extend_from_slice(&[1, key.len() as u8]);
            bytes.extend_from_slice(key.as_bytes());
            bytes.push(value.len() as u8);
            bytes.extend_from_slice(value.as_bytes());
        }
        bytes
    }

    pub(crate) fn fixture(root: &Path, rows: &[(&str, &str)]) {
        fs::create_dir(root).unwrap();
        fs::write(root.join("CURRENT"), b"MANIFEST-000001\n").unwrap();
        fs::write(
            root.join("MANIFEST-000001"),
            log_record(1, &[2, 2, 3, 3, 4, 0]),
        )
        .unwrap();
        fs::write(root.join("000002.log"), log_record(1, &batch(rows))).unwrap();
    }

    #[test]
    fn invalid_batch_cannot_apply_a_prefix() {
        let mut bytes = batch(&[("a", "1"), ("b", "2")]);
        bytes.pop();
        let mut rows = Rows::new();
        assert!(apply_batch(&bytes, &mut rows).is_err());
        assert!(rows.is_empty());
    }

    #[test]
    fn incomplete_tail_is_ignored_but_a_bad_checksum_fails() {
        let mut bytes = log_record(1, b"complete");
        let tail = log_record(1, b"incomplete");
        bytes.extend_from_slice(&tail[..tail.len() - 3]);
        let mut records = Vec::new();
        visit_log(&bytes, |payload| {
            records.push(payload.to_vec());
            Ok(())
        })
        .unwrap();
        assert_eq!(records, [b"complete".to_vec()]);
        bytes[7] ^= 1;
        assert_eq!(
            visit_log(&bytes, |_| Ok(())).unwrap_err(),
            invalid("log-checksum")
        );
    }

    #[test]
    fn crc_and_unsupported_compression() {
        let unmasked = masked_crc(&[b"123456789"])
            .wrapping_sub(0xa282ead8)
            .rotate_left(15);
        assert_eq!(unmasked, 0xe3069283);
        let mut bytes = vec![1, 2, 3, 1];
        bytes.extend_from_slice(&masked_crc(&[&bytes]).to_le_bytes());
        assert_eq!(
            Handle { offset: 0, size: 3 }.payload(&bytes),
            Err(Failure::UnsupportedCompression)
        );
    }
}
