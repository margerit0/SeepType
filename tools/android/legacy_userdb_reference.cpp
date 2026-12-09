// SPDX-License-Identifier: GPL-3.0-or-later
// Desktop fixture writer and reference iterator. Link only to pinned LevelDB.
#include <iostream>
#include <memory>
#include <stdexcept>
#include <string>

#include "leveldb/db.h"
#include "leveldb/write_batch.h"

namespace {

void check(const leveldb::Status& status) {
    if (!status.ok()) throw std::runtime_error(status.ToString());
}

std::unique_ptr<leveldb::DB> open(const char* path, bool create) {
    leveldb::Options options;
    options.create_if_missing = create;
    options.error_if_exists = create;
    options.paranoid_checks = true;
    options.compression = leveldb::kNoCompression;
    leveldb::DB* raw = nullptr;
    check(leveldb::DB::Open(options, path, &raw));
    return std::unique_ptr<leveldb::DB>(raw);
}

void generate(const char* path, bool compact) {
    auto db = open(path, true);
    leveldb::WriteOptions options;
    options.sync = true;
    leveldb::WriteBatch base;
    base.Put("\x01/db_type", "userdb");
    base.Put("", "400");  // Legacy empty-key clock fallback.
    base.Put("hai \t还", "c=2147483647 d=99999 t=22");
    base.Put("huan \t还", "c=-2147483648 d=12.3456789012345 t=32");
    base.Put("ni hao \t你好", "c=0 d=0.1 t=20");
    base.Put("ming chao \t明朝", "c=10 d=2.3456789 t=200");
    base.Put("gong yuan \t公园", "c=1 d=0.99501 t=280");
    if (compact) {
        for (int i = 0; i < 500; ++i) {
            base.Put("he cheng \t合成" + std::to_string(i), "c=0 d=0.125 t=390");
        }
    }
    check(db->Write(options, &base));
    if (compact) db->CompactRange(nullptr, nullptr);

    leveldb::WriteBatch change;
    change.Delete("ming chao \t明朝");  // Physical deletion.
    change.Put("gong yuan \t公园", "c=-7 d=1.75 t=399");  // Logical forget.
    change.Put("gong yuan \t公园", "c=-8 d=1.875 t=400");
    std::string long_key = "chang \t";
    for (int i = 0; i < 22000; ++i) long_key += "长";
    change.Put(long_key, "c=1 d=0.75 t=400");  // More than two physical WAL fragments.
    check(db->Write(options, &change));

    leveldb::WriteBatch tail;
    tail.Put("\x01/tick", "410");
    tail.Put("ce shi \t测试", "c=2 d=1.8 t=410");
    check(db->Write(options, &tail));
}

void hex(const leveldb::Slice& bytes) {
    static const char digits[] = "0123456789abcdef";
    for (unsigned char byte : bytes.ToString()) {
        std::cout << digits[byte >> 4] << digits[byte & 15];
    }
}

void dump(const char* copy) {
    auto db = open(copy, false);
    leveldb::ReadOptions options;
    options.verify_checksums = true;
    std::unique_ptr<leveldb::Iterator> iterator(db->NewIterator(options));
    for (iterator->SeekToFirst(); iterator->Valid(); iterator->Next()) {
        hex(iterator->key());
        std::cout << '\t';
        hex(iterator->value());
        std::cout << '\n';
    }
    check(iterator->status());
}

}  // namespace

int main(int argc, char** argv) {
    try {
        if (argc != 3) throw std::runtime_error("expected wal, table or dump followed by a fixture path");
        const std::string mode(argv[1]);
        if (mode == "wal" || mode == "table") generate(argv[2], mode == "table");
        else if (mode == "dump") dump(argv[2]);
        else throw std::runtime_error("unknown fixture mode");
    } catch (const std::exception& error) {
        std::cerr << error.what() << '\n';
        return 1;
    }
}
