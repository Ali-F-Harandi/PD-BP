// A DS cart read from the SD card as the game asks for it (the 3DS has no mmap, and HeartGold's 128 MB or Black 2's
// 512 MB never fit in memory): 32 KB chunks in a small cache, filled by one fread each. Appended to the build copy of
// DSperate's cart/rom_source.cpp inside its namespace (dsperate.cmake), so it can build a RomSource.
//
// page() hands out pointers into the cache, which DSperate keeps between reads (Cart's page_ for the page it reads
// through), so the two chunks served last are never the ones thrown out.

struct RomSource::Stream {
    static constexpr u32 CHUNK = 32 * 1024;
    std::FILE* f = nullptr;
    u32 chunks = 0;               // in the image
    u32 slots = 0;
    std::vector<u16> slotOf;      // chunk -> slot + 1 (0 = not loaded)
    std::vector<u32> chunkOf;     // slot -> chunk (~0 = empty)
    std::vector<u8> used;         // the clock's reference bit per slot
    std::vector<u8> data;         // slots * CHUNK
    u32 hand = 0;
    u32 recent[2] = { ~0u, ~0u }; // the last two slots served
};

namespace {
u32 g_stream_slots = 256;   // 8 MB
RomSource::StreamStats g_stream_stats{};
} // namespace

void RomSource::set_stream_slots(u32 slots) { g_stream_slots = slots < 4 ? 4 : slots > 2048 ? 2048 : slots; }
RomSource::StreamStats RomSource::stream_stats() { return g_stream_stats; }

void pd_stream_close(RomSource::Stream* s) {
    if (!s) return;
    if (s->f) std::fclose(s->f);
    delete s;
}

const u8* RomSource::stream_page(u32 p) const {
    Stream* s = stream_;
    const u32 chunk = p / Stream::CHUNK;
    if (chunk >= s->chunks) return ff_page();
    u32 slot;
    if (s->slotOf[chunk]) {
        slot = s->slotOf[chunk] - 1u;
    } else {
        // The clock, skipping the two slots served last (their pointers may still be held).
        for (;;) {
            slot = s->hand;
            s->hand = (s->hand + 1) % s->slots;
            if (slot == s->recent[0] || slot == s->recent[1]) continue;
            if (s->used[slot]) { s->used[slot] = 0; continue; }
            break;
        }
        if (s->chunkOf[slot] != ~0u) s->slotOf[s->chunkOf[slot]] = 0;
        const auto t0 = std::chrono::steady_clock::now();
        u8* dst = s->data.data() + static_cast<size_t>(slot) * Stream::CHUNK;
        const u64 at = static_cast<u64>(chunk) * Stream::CHUNK;
        size_t got = 0;
        if (std::fseek(s->f, static_cast<long>(at), SEEK_SET) == 0) got = std::fread(dst, 1, Stream::CHUNK, s->f);
        if (got < Stream::CHUNK) std::memset(dst + got, 0xFF, Stream::CHUNK - got);
        g_stream_stats.misses++;
        g_stream_stats.bytes += got;
        g_stream_stats.ns += static_cast<u64>(std::chrono::duration_cast<std::chrono::nanoseconds>(std::chrono::steady_clock::now() - t0).count());
        s->chunkOf[slot] = chunk;
        s->slotOf[chunk] = static_cast<u16>(slot + 1);
    }
    s->used[slot] = 1;
    if (s->recent[0] != slot) { s->recent[1] = s->recent[0]; s->recent[0] = slot; }
    return s->data.data() + static_cast<size_t>(slot) * Stream::CHUNK + (p % Stream::CHUNK);
}

std::unique_ptr<RomSource> RomSource::stream_file(const std::string& path, std::string& err) {
    std::FILE* f = std::fopen(path.c_str(), "rb");
    if (!f) { err = std::strerror(errno); return nullptr; }
    std::setvbuf(f, nullptr, _IONBF, 0);
    long len = -1;
    if (std::fseek(f, 0, SEEK_END) == 0) len = std::ftell(f);
    if (len <= 0) { err = "empty"; std::fclose(f); return nullptr; }
    if (static_cast<u64>(len) > MAX_ROM) { err = "larger than any DS card"; std::fclose(f); return nullptr; }

    auto* s = new (std::nothrow) Stream;
    if (!s) { err = "out of memory"; std::fclose(f); return nullptr; }
    s->f = f;
    s->chunks = static_cast<u32>((static_cast<u64>(len) + Stream::CHUNK - 1) / Stream::CHUNK);
    s->slots = g_stream_slots < s->chunks ? g_stream_slots : s->chunks;
    if (s->slots < 4) s->slots = 4;
    s->slotOf.assign(s->chunks, 0);
    s->chunkOf.assign(s->slots, ~0u);
    s->used.assign(s->slots, 0);
    s->data.resize(static_cast<size_t>(s->slots) * Stream::CHUNK);

    std::unique_ptr<RomSource> r(new RomSource);
    r->stream_ = s;
    r->size_ = static_cast<u32>(len);
    r->finish();
    const u32 rem = r->size_ & (PAGE - 1);
    if (rem) {   // the partial last page, real bytes then 0xFF (finish() can't copy it without data_)
        std::fseek(f, static_cast<long>(r->size_ - rem), SEEK_SET);
        if (std::fread(r->tail_.data(), 1, rem, f) != rem) { err = "short read"; return nullptr; }
    }
    return r;
}
