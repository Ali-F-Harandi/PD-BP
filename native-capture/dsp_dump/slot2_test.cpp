// pk_nds_slot2_test on DSperate: the app's calls (pk_nds_core.cpp) handed straight to its glue. dsp_slot2_test ROM SAVE GBA_ROM GBA_SAVE.
#include "pk_nds_cores.h"

#include <vector>

static std::vector<uint8_t> slotRom, slotSave;

extern "C" {
uint32_t pk_nds_hm_owned(void) { return 0; }   // pk_nds_core.cpp's
void pk_nds_set_slot2(const uint8_t* rom, size_t n, const uint8_t* save, size_t m)
{
    slotRom.assign(rom, rom + (rom ? n : 0));
    slotSave.assign(save, save + (save ? m : 0));
}
bool pk_nds_init(const char* rom, const char* save, int rate)
{
    pk_ndsd_deinit();
    if (!pk_ndsd_init(rom, save, rate)) return false;
    if (!slotRom.empty()) pk_ndsd_slot2_put(slotRom.data(), slotRom.size(), slotSave.data(), slotSave.size());
    slotRom.clear();
    slotSave.clear();
    return true;
}
void pk_nds_deinit(void) { pk_ndsd_deinit(); }
void pk_nds_set_keys(uint32_t keys) { pk_ndsd_set_keys(keys); }
void pk_nds_touch(bool down, int x, int y) { pk_ndsd_touch(down, x, y); }
void pk_nds_run_frame(void) { pk_ndsd_run_frame(); }
bool pk_nds_slot2_in(void) { return pk_ndsd_slot2_in(); }
size_t pk_nds_slot2_save(uint8_t* out, size_t cap) { return pk_ndsd_slot2_save(out, cap); }
bool pk_nds_save_state(const char* path) { return pk_ndsd_save_state(path); }
bool pk_nds_load_state(const char* path) { return pk_ndsd_load_state(path); }
}

#include "../../shared/src/commonTest/cpp/pk_nds_slot2_test.cpp"
