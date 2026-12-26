// GPL-3.0. PokeDaisy's desktop 3DS core: Azahar's own libretro core (third_party/azahar/src/citra_libretro, its entry points
// renamed azahar_retro_* by CMakeLists.txt) with the app's companion over it (pk_n3ds_overlay.cpp). This file is what the
// frontend calls: it passes Azahar's frame, sound and saves through as they are, answers the few options the companion owns,
// and gives the game the keys, the sticks and the touch screen the companion leaves it.
#include "pk_n3ds_overlay.h"

#include "core/core.h"
#include "core/hle/kernel/kernel.h"
#include "core/hle/kernel/process.h"
#include "core/memory.h"
#include "libretro.h"
#include "video_core/pk_wide.h"

#include <cstring>
#include <string>
#include <vector>

extern "C" {
void azahar_retro_init(void);
void azahar_retro_deinit(void);
void azahar_retro_set_environment(retro_environment_t);
void azahar_retro_set_video_refresh(retro_video_refresh_t);
void azahar_retro_set_audio_sample(retro_audio_sample_t);
void azahar_retro_set_audio_sample_batch(retro_audio_sample_batch_t);
void azahar_retro_set_input_poll(retro_input_poll_t);
void azahar_retro_set_input_state(retro_input_state_t);
void azahar_retro_get_system_info(retro_system_info*);
void azahar_retro_get_system_av_info(retro_system_av_info*);
void azahar_retro_set_controller_port_device(unsigned, unsigned);
void azahar_retro_reset(void);
void azahar_retro_run(void);
size_t azahar_retro_serialize_size(void);
bool azahar_retro_serialize(void*, size_t);
bool azahar_retro_unserialize(const void*, size_t);
void azahar_retro_cheat_reset(void);
void azahar_retro_cheat_set(unsigned, bool, const char*);
bool azahar_retro_load_game(const retro_game_info*);
bool azahar_retro_load_game_special(unsigned, const retro_game_info*, size_t);
void azahar_retro_unload_game(void);
unsigned azahar_retro_get_region(void);
void* azahar_retro_get_memory_data(unsigned);
size_t azahar_retro_get_memory_size(unsigned);
}

namespace {

retro_environment_t env_cb;
retro_video_refresh_t video_cb;
retro_audio_sample_batch_t batch_cb;
retro_input_poll_t poll_cb;
retro_input_state_t input_cb;

bool vulkan = false, hostScreens = false, loaded = false;
std::string resolutionValue = "1";
int resolution = 1;
bool optionsChanged = false;
N3dsGameInput given;
// The frame Azahar handed over, passed on once the companion has read the game and said where its screens go.
struct { const void* data = nullptr; unsigned w = 0, h = 0; size_t pitch = 0; bool have = false; } frame;

bool environment(unsigned cmd, void* data)
{
    if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE && data) {
        auto* v = static_cast<retro_variable*>(data);
        // Ours to say where the host lays the screens out: both whole and side by side, the touch screen fed by us.
        static const struct { const char *key, *value; } ours[] = {
            {"citra_layout_option", "side_by_side"}, {"citra_swap_screen", "Top"},
            {"citra_enable_mouse_touchscreen", "disabled"}, {"citra_enable_touch_touchscreen", "enabled"},
            {"citra_analog_function", "c_stick"},
        };
        if (hostScreens && v->key)
            for (const auto& o : ours)
                if (!std::strcmp(o.key, v->key)) { v->value = o.value; return true; }
        if (hostScreens && v->key && !std::strcmp(v->key, "citra_resolution_factor")) { v->value = resolutionValue.c_str(); return true; }
    }
    if (cmd == RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE && data) {
        const bool known = env_cb(cmd, data);
        if (!known) *static_cast<bool*>(data) = false;
        if (optionsChanged) *static_cast<bool*>(data) = true;
        optionsChanged = false;
        return true;
    }
    if (cmd == RETRO_ENVIRONMENT_SET_HW_RENDER && data) {
        const bool ok = env_cb(cmd, data);
        if (ok && static_cast<retro_hw_render_callback*>(data)->context_type == RETRO_HW_CONTEXT_VULKAN) vulkan = true;
        return ok;
    }
    return env_cb(cmd, data);
}

void video(const void* data, unsigned w, unsigned h, size_t pitch)
{
    // Without Vulkan the picture is Azahar's own memory, freed as soon as this returns: a copy is kept to pass on.
    static std::vector<uint8_t> kept;
    if (data && data != RETRO_HW_FRAME_BUFFER_VALID) {
        const auto* from = static_cast<const uint8_t*>(data);
        kept.assign(from, from + pitch * h);
        data = kept.data();
    }
    frame = {data, w, h, pitch, true};
}

size_t audio(const int16_t* data, size_t frames)
{
    if (n3ds_overlay_ff_silent()) {
        static std::vector<int16_t> quiet;
        quiet.assign(frames * 2, 0);
        return batch_cb(quiet.data(), frames);
    }
    return batch_cb(data, frames);
}

int16_t pointer_at(int at, int size) // a pixel of [size] as the pointer's -0x7fff..0x7fff, its middle
{
    const int v = int((at + 0.5) * 2 * 0x7FFF / size) - 0x7FFF;
    return int16_t(v < -0x7FFF ? -0x7FFF : v > 0x7FFF ? 0x7FFF : v == 0 ? 1 : v);
}

int16_t input(unsigned port, unsigned device, unsigned index, unsigned id)
{
    if (port || !hostScreens) return input_cb(port, device, index, id);
    if (device == RETRO_DEVICE_JOYPAD) {
        // L3 and R3 are the companion's here (Azahar's swap of its screens and its stick cursor).
        const unsigned keys = given.keys & ~((1u << RETRO_DEVICE_ID_JOYPAD_L3) | (1u << RETRO_DEVICE_ID_JOYPAD_R3));
        return id == RETRO_DEVICE_ID_JOYPAD_MASK ? int16_t(keys) : int16_t(keys >> id & 1);
    }
    if (device == RETRO_DEVICE_ANALOG) {
        if (index == RETRO_DEVICE_INDEX_ANALOG_LEFT) return int16_t(id == RETRO_DEVICE_ID_ANALOG_X ? given.leftX : given.leftY);
        if (index == RETRO_DEVICE_INDEX_ANALOG_RIGHT) return int16_t(id == RETRO_DEVICE_ID_ANALOG_X ? given.rightX : given.rightY);
        return 0;
    }
    if (device == RETRO_DEVICE_POINTER) {
        if (id == RETRO_DEVICE_ID_POINTER_PRESSED) return given.touch;
        if (!given.touch) return 0;
        if (id == RETRO_DEVICE_ID_POINTER_X) return pointer_at((400 + given.touchX) * resolution, 720 * resolution);
        if (id == RETRO_DEVICE_ID_POINTER_Y) return pointer_at(given.touchY * resolution, 240 * resolution);
        return 0;
    }
    return input_cb(port, device, index, id);
}

Core::System& azahar() { return Core::System::GetInstance(); }

bool memory(uint32_t address, void* out, const void* in, size_t n)
{
    if (!loaded || !n || !azahar().IsPoweredOn()) return false;
    auto process = azahar().Kernel().GetCurrentProcess();
    if (!process) return false;
    auto& mem = azahar().Memory();
    // Every page of it, so a stale pointer reads nothing rather than half.
    for (uint64_t at = address & ~0xFFFull; at < uint64_t(address) + n; at += 0x1000)
        if (at > 0xFFFFFFFF || !mem.IsValidVirtualAddress(*process, uint32_t(at))) return false;
    if (out) mem.ReadBlock(*process, address, out, n);
    else mem.WriteBlock(*process, address, in, n);
    return true;
}

// The window, as the host tells it: pokedaisy_panel's WxH.
void window_size()
{
    retro_variable v {"pokedaisy_panel", nullptr};
    int w = 0, h = 0;
    if (!env_cb(RETRO_ENVIRONMENT_GET_VARIABLE, &v) || !v.value || std::sscanf(v.value, "%dx%d", &w, &h) != 2) return;
    n3ds_overlay_window(w, h);
}

void resolution_sync()
{
    const int want = n3ds_overlay_resolution();
    if (want == resolution) return;
    resolution = want;
    resolutionValue = std::to_string(want);
    optionsChanged = true;
}

} // namespace

RETRO_API void retro_set_environment(retro_environment_t cb)
{
    env_cb = cb;
    pd_screens probe {};
    probe.count = PD_ENV_PROBE;
    hostScreens = cb(PD_ENV_SET_SCREENS, &probe) && probe.count == 0;
    azahar_retro_set_environment(environment);
}
RETRO_API void retro_set_video_refresh(retro_video_refresh_t cb) { video_cb = cb; azahar_retro_set_video_refresh(video); }
RETRO_API void retro_set_audio_sample(retro_audio_sample_t cb) { azahar_retro_set_audio_sample(cb); }
RETRO_API void retro_set_audio_sample_batch(retro_audio_sample_batch_t cb) { batch_cb = cb; azahar_retro_set_audio_sample_batch(audio); }
RETRO_API void retro_set_input_poll(retro_input_poll_t cb) { poll_cb = cb; azahar_retro_set_input_poll(cb); }
RETRO_API void retro_set_input_state(retro_input_state_t cb) { input_cb = cb; azahar_retro_set_input_state(input); }
RETRO_API void retro_init(void) { azahar_retro_init(); }
RETRO_API void retro_deinit(void) { azahar_retro_deinit(); }
RETRO_API unsigned retro_api_version(void) { return RETRO_API_VERSION; }
RETRO_API void retro_get_system_info(retro_system_info* info) { azahar_retro_get_system_info(info); }
RETRO_API void retro_get_system_av_info(retro_system_av_info* info) { azahar_retro_get_system_av_info(info); }
RETRO_API void retro_set_controller_port_device(unsigned port, unsigned device) { azahar_retro_set_controller_port_device(port, device); }
RETRO_API unsigned retro_get_region(void) { return azahar_retro_get_region(); }
RETRO_API void* retro_get_memory_data(unsigned id) { return azahar_retro_get_memory_data(id); }
RETRO_API size_t retro_get_memory_size(unsigned id) { return azahar_retro_get_memory_size(id); }
RETRO_API void retro_cheat_reset(void) { azahar_retro_cheat_reset(); }
RETRO_API void retro_cheat_set(unsigned i, bool on, const char* code) { azahar_retro_cheat_set(i, on, code); }

RETRO_API bool retro_load_game(const retro_game_info* info)
{
    frame = {};
    given = {};
    vulkan = false;
    resolution = 1;
    resolutionValue = "1";
    if (!azahar_retro_load_game(info)) return false;
    loaded = true;
    const char* dir = nullptr;
    env_cb(RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY, &dir);
    N3dsOverlayHost host;
    host.environment = [](unsigned cmd, void* data) { return env_cb(cmd, data); };
    host.read = [](uint32_t at, void* out, size_t n) { return memory(at, out, nullptr, n); };
    host.write = [](uint32_t at, const void* data, size_t n) { return memory(at, nullptr, data, n); };
    host.saveState = [](std::vector<uint8_t>& out) {
        out.resize(azahar_retro_serialize_size());
        if (!out.empty() && azahar_retro_serialize(out.data(), out.size())) return true;
        out.clear();
        return false;
    };
    host.loadState = [](const std::vector<uint8_t>& in) { return azahar_retro_unserialize(in.data(), in.size()); };
    host.vulkan = vulkan;
    if (hostScreens) n3ds_overlay_load(info->path, dir, std::move(host));
    return true;
}
RETRO_API bool retro_load_game_special(unsigned, const retro_game_info* info, size_t) { return retro_load_game(info); }
RETRO_API void retro_unload_game(void)
{
    if (hostScreens) {
        n3ds_overlay_before_state();
        n3ds_overlay_close();
        pd_screens none {};
        env_cb(PD_ENV_SET_SCREENS, &none);
    }
    VideoCore::PkWide::Set(1, 1);
    loaded = false;
    azahar_retro_unload_game();
}
RETRO_API void retro_reset(void)
{
    azahar_retro_reset();
    if (hostScreens) n3ds_overlay_loaded();
}

RETRO_API void retro_run(void)
{
    if (!hostScreens) { // a frontend that lays the frame out itself: Azahar's core as it is
        azahar_retro_run();
        if (frame.have) video_cb(frame.data, frame.w, frame.h, frame.pitch);
        frame.have = false;
        return;
    }
    window_size();
    poll_cb();
    n3ds_overlay_dual();
    N3dsInput in;
    in.keys = uint16_t(input_cb(0, RETRO_DEVICE_JOYPAD, 0, RETRO_DEVICE_ID_JOYPAD_MASK));
    in.leftX = input_cb(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_LEFT, RETRO_DEVICE_ID_ANALOG_X);
    in.leftY = input_cb(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_LEFT, RETRO_DEVICE_ID_ANALOG_Y);
    in.rightX = input_cb(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_RIGHT, RETRO_DEVICE_ID_ANALOG_X);
    in.rightY = input_cb(0, RETRO_DEVICE_ANALOG, RETRO_DEVICE_INDEX_ANALOG_RIGHT, RETRO_DEVICE_ID_ANALOG_Y);
    in.pointerDown = input_cb(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_PRESSED) != 0;
    in.wheel = input_cb(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELDOWN) - input_cb(0, RETRO_DEVICE_MOUSE, 0, RETRO_DEVICE_ID_MOUSE_WHEELUP);
    static pd_screens screens;
    if (screens.w > 0 && screens.h > 0) {
        const int x = input_cb(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_X);
        const int y = input_cb(0, RETRO_DEVICE_POINTER, 0, RETRO_DEVICE_ID_POINTER_Y);
        in.pointerX = int((x + 0x7FFF) / double(2 * 0x7FFF) * screens.w);
        in.pointerY = int((y + 0x7FFF) / double(2 * 0x7FFF) * screens.h);
    }
    given = n3ds_overlay_input(in);
    float widen = 1, zoom = 1;
    n3ds_overlay_view(widen, zoom);
    VideoCore::PkWide::Set(widen, zoom);
    resolution_sync();
    azahar_retro_run();
    n3ds_overlay_frame();
    if (n3ds_overlay_screens(screens)) env_cb(PD_ENV_SET_SCREENS, &screens);
    if (frame.have) video_cb(frame.data, frame.w, frame.h, frame.pitch);
    frame.have = false;
}

// Azahar makes the state when it's asked the size, and retro_serialize hands that one over.
RETRO_API size_t retro_serialize_size(void)
{
    if (hostScreens) n3ds_overlay_before_state(); // the game's own camera goes in, not ZOOM's
    return azahar_retro_serialize_size();
}
RETRO_API bool retro_serialize(void* data, size_t size) { return azahar_retro_serialize(data, size); }
RETRO_API bool retro_unserialize(const void* data, size_t size)
{
    if (hostScreens && n3ds_overlay_load_held()) return false; // SHINY HUNT: a shiny is out
    if (!azahar_retro_unserialize(data, size)) return false;
    if (hostScreens) n3ds_overlay_loaded();
    return true;
}
