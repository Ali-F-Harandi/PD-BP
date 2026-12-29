// The app's way into Azahar (3DS games): boot a cart on the caller's thread, draw with Vulkan to one or two Android
// surfaces, and take buttons, the circle pad and touches. The JNI functions belong to com.pokedaisy.app.n3ds.N3dsNative.
//
// Screens: with two surfaces, the main one shows the top screen alone and the second one the touch screen alone (the
// Thor's two displays, or ONE SCREEN's floating touch window); with one, the main surface shows both in the layout the
// app asks for. Which it is is decided at boot, from the surfaces there are.
//
// Built twice: against Azahar (n3ds/, libpk_n3ds.so) and against Azahar RF (n3dsrf/, libpk_n3ds_rf.so, PK_N3DS_RF). Both
// can be loaded in one process (3DS CORE switched between games), so neither exports its JNI functions by name: ART binds
// a native method to the first library that has the symbol, and the second core would never run. Each exports one
// function, N3dsNative.bindAzahar / bindAzaharRf (the version script, exports.map), which registers every N3dsNative
// method to its own library; the app calls it before the core's first use and on every switch.
#include <android/log.h>
#include <android/native_window.h>
#include <android/native_window_jni.h>
#include <media/NdkImageReader.h>
#include <dlfcn.h>
#include <jni.h>
#ifdef PK_N3DS_PROFILE
#include <sys/system_properties.h>

#include <cstdlib>

#include <fmt/format.h>
#endif

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <utility>
#include <vector>

#include "audio_core/sink_details.h"
#include "common/android_utils.h"
// Azahar keeps it in its own folder; Azahar RF moved it up a level.
#if __has_include("common/dynamic_library/dynamic_library.h")
#include "common/dynamic_library/dynamic_library.h"
#else
#include "common/dynamic_library.h"
#endif
#include "common/file_util.h"
#include "common/logging/backend.h"
#include "common/logging/filter.h"
#include "common/logging/log.h"
#include "common/settings.h"
#include "core/cheats/cheats.h"
#include "core/cheats/gateway_cheat.h"
#include "core/core.h"
#include "core/frontend/applets/default_applets.h"
#include "core/frontend/emu_window.h"
#include "core/frontend/framebuffer_layout.h"
#include "core/hle/kernel/process.h"
#include "core/memory.h"
#include "core/frontend/input.h"
#include "core/hle/service/service.h"
#include "core/loader/loader.h"
#include "core/perf_stats.h"
#include "video_core/gpu.h"
#ifdef PK_N3DS_RF
#include "common/diagnostics.h"
#include "video_core/pk_zoom.h" // BATTLE ZOOM: our Azahar RF patch (EXPAND is Azahar RF's own wide_top_screen)
#else
#include "video_core/pk_wide.h" // EXPAND / BATTLE ZOOM: our Azahar patch
#endif
#include "video_core/renderer_base.h"

#ifdef PK_N3DS_RF
// Azahar RF's renderer keeps no device-lost flag (our RF patch has none): the run loop's own, set where it catches a
// vk::DeviceLostError, so a lost GPU still ends the game with its message.
#include <atomic>
namespace Vulkan {
namespace { std::atomic<bool> pkDeviceLost{false}; }
bool DeviceLost() noexcept { return pkDeviceLost.load(); }
void SetDeviceLost(const char* where) noexcept {
    if (!pkDeviceLost.exchange(true)) __android_log_print(ANDROID_LOG_WARN, "pokedaisy/n3ds", "GPU device lost (%s)", where);
}
void ClearDeviceLost() noexcept { pkDeviceLost.store(false); }
} // namespace Vulkan
#else
// From video_core/renderer_vulkan/vk_common.h (our Azahar patch), declared here: this target doesn't see Vulkan's headers.
namespace Vulkan {
bool DeviceLost() noexcept;
void SetDeviceLost(const char* where) noexcept;
void ClearDeviceLost() noexcept;
} // namespace Vulkan
#endif

#define PKLOG(...) __android_log_print(ANDROID_LOG_INFO, "pokedaisy/n3ds", __VA_ARGS__)

namespace {

std::string fromJava(JNIEnv* env, jstring s) {
    if (!s) return {};
    const char* chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars ? chars : "";
    if (chars) env->ReleaseStringUTFChars(s, chars);
    return out;
}

// On Android Azahar reads every path relative to its user folder (AndroidUtils::TranslateFilePath, the folder from
// N3dsAndroidUtils.getUserDirectory); "!" in front marks a real path, which a cart's is.
std::string nativePath(const std::string& path) {
    return path.empty() || path[0] == '!' ? path : "!" + path;
}

// ---- Vulkan and the windows --------------------------------------------------------------------------------------

std::shared_ptr<Common::DynamicLibrary> vulkanLibrary;

class VulkanContext final : public Frontend::GraphicsContext {
public:
    std::shared_ptr<Common::DynamicLibrary> GetDriverLibrary() override {
        return vulkanLibrary;
    }
};

// EXPAND (video_core/pk_wide.h): the main surface's shape when it shows the top screen alone. Defined below.
void applyWide();

// One Android surface. Vulkan presents from the game thread itself, so there's no context to make current.
class PkWindow final : public Frontend::EmuWindow {
public:
    PkWindow(ANativeWindow* surface, bool secondary) : EmuWindow(secondary) {
        SetSurface(surface);
    }
    // True when it changed (the renderer then has to rebuild its swapchain).
    bool SetSurface(ANativeWindow* surface) {
        const int w = surface ? ANativeWindow_getWidth(surface) : 0;
        const int h = surface ? ANativeWindow_getHeight(surface) : 0;
        if (surface == current && w == width && h == height) return false;
        current = surface, width = w, height = h;
        window_info.type = Frontend::WindowSystemType::Android;
        window_info.render_surface = surface;
        UpdateCurrentFramebufferLayout(std::max(w, 1), std::max(h, 1), false);
        if (!isSecondary()) applyWide();
        return true;
    }
    int Width() const {
        return width;
    }
    int Height() const {
        return height;
    }
    void PollEvents() override {
        ++frames;
    }
    std::unique_ptr<Frontend::GraphicsContext> CreateSharedContext() const override {
        return std::make_unique<VulkanContext>();
    }
    std::shared_ptr<Common::DynamicLibrary> GetDriverLibrary() override {
        return vulkanLibrary;
    }
    std::atomic<u64> frames{0};

private:
    ANativeWindow* current = nullptr;
    int width = 0, height = 0;
};

std::mutex surfaceMutex;

// EXPAND and BATTLE ZOOM (setWide): what the app asks; the widening itself comes from the main surface.
std::atomic_bool wideExpand{false};
std::atomic<float> wideZoom{1.f};
std::atomic<float> wideShown{1.f}; // the top screen's widening now (1 = 5:3)
bool wideTwoSurfaces = false;      // this game's main surface shows the top screen alone (set at boot)
std::condition_variable surfaceCv;         // a surface came (setSurface)
ANativeWindow* surfaces[2] = {};           // [0] main, [1] second
std::unique_ptr<PkWindow> windows[2];     // live while a game runs
// The game's renderer is there to be told of a new surface: from the end of the boot to the start of the shutdown, both
// under surfaceMutex. IsPoweredOn() alone isn't enough: the shutdown frees the renderer on the game's thread without that
// lock, so a stop() that had just asked it met a renderer half gone (Crashlytics 4af09d05, a 3DS game closed as it
// started).
bool rendererUp = false;
// A stand-in surface for a window whose own went away while a game ran (stop()): Azahar's Vulkan presenter waits for a
// new surface forever once a frame meets a dead one (vk_present_window.cpp's recreate_swapchain), and the game then
// never shuts down (2026-11-29: the next 3DS game never started). Its frames are read and dropped so it never fills.
AImageReader* standIns[2] = {};
std::vector<AImageReader*> oldStandIns;    // replaced by a real surface mid-shutdown: deleted with the rest

// The top screen widened to the main surface's shape (EXPAND: only while that surface shows the top screen alone and is
// wider than 5:3), the top screen stretched to fill it, and the zoom passed on. Any thread.
// Azahar RF widens the picture itself (Settings::values.wide_top_screen: it draws for the top screen's shape on the
// surface, RendererVulkan::UpdateWideFactor, keeping the game's flat draws in their shape) to at most twice 5:3, so
// EXPAND turns that on with the stretched top screen and asks no more of it; our patch adds the zoom (pk_zoom.h).
void applyWide() {
#ifdef PK_N3DS_RF
    constexpr float maxWiden = 2.f;
#else
    constexpr float maxWiden = 2.5f;
#endif
    float widen = 1.f;
    PkWindow* main = windows[0].get();
    if (wideExpand && wideTwoSurfaces && main && main->Width() > 0 && main->Height() > 0) {
        const float aspect = static_cast<float>(main->Width()) / main->Height();
        widen = std::clamp(aspect / (400.f / 240.f), 1.f, maxWiden);
        if (widen < 1.01f) widen = 1.f; // a hair over 5:3: not worth a stretched picture
    }
    const bool stretch = widen > 1.f;
#ifdef PK_N3DS_RF
    const bool relayout = Settings::values.screen_top_stretch.GetValue() != stretch ||
                          Settings::values.wide_top_screen.GetValue() != stretch;
    Settings::values.wide_top_screen = stretch;
#else
    const bool relayout = Settings::values.screen_top_stretch.GetValue() != stretch;
#endif
    if (relayout) {
        Settings::values.screen_top_stretch = stretch;
        Settings::values.screen_top_leftright_padding = 0;
        Settings::values.screen_top_topbottom_padding = 0;
        if (main && main->Width() > 0 && main->Height() > 0)
            main->UpdateCurrentFramebufferLayout(main->Width(), main->Height(), false);
    }
    wideShown = widen;
#ifdef PK_N3DS_RF
    VideoCore::PkZoom::Set(wideZoom);
#else
    VideoCore::PkWide::Set(widen, wideZoom);
#endif
}

void dropStandInImage(void*, AImageReader* reader) {
    AImage* image = nullptr;
    while (AImageReader_acquireNextImage(reader, &image) == AMEDIA_OK && image) {
        AImage_delete(image);
        image = nullptr;
    }
}

// With surfaceMutex held: the renderer makes its swapchain again from window [which]'s new surface.
void tellRenderer(int which) {
    auto& system = Core::System::GetInstance();
    if (rendererUp && system.IsPoweredOn()) system.GPU().Renderer().NotifySurfaceChanged(which == 1);
}

// With surfaceMutex held.
void giveStandIn(int which) {
    AImageReader* reader = nullptr;
    if (AImageReader_new(64, 64, AIMAGE_FORMAT_RGBA_8888, 8, &reader) != AMEDIA_OK || !reader) return;
    AImageReader_ImageListener listener{nullptr, dropStandInImage};
    AImageReader_setImageListener(reader, &listener);
    ANativeWindow* window = nullptr;
    if (AImageReader_getWindow(reader, &window) != AMEDIA_OK || !window) {
        AImageReader_delete(reader);
        return;
    }
    ANativeWindow_acquire(window);
    surfaces[which] = window;
    standIns[which] = reader;
    if (windows[which] && windows[which]->SetSurface(window)) tellRenderer(which);
}

// With surfaceMutex held. A window left without its surface may hold the presenter (and so the shutdown): it gets one to
// finish on.
void standInsForShutdown() {
    for (int i = 0; i < 2; i++) {
        if (!windows[i] || surfaces[i]) continue;
        PKLOG("stop: surface %d is gone, a stand-in for the shutdown", i);
        giveStandIn(i);
    }
}

// With surfaceMutex held: the stand-ins go once the game is down.
void dropStandIns() {
    for (auto* reader : oldStandIns) AImageReader_delete(reader);
    oldStandIns.clear();
    for (int i = 0; i < 2; i++) {
        if (!standIns[i]) continue;
        if (surfaces[i]) ANativeWindow_release(surfaces[i]);
        surfaces[i] = nullptr;
        AImageReader_delete(standIns[i]);
        standIns[i] = nullptr;
    }
}

// ---- Input: our own devices, read by the HID service every frame -------------------------------------------------

std::atomic<u32> buttonBits{0};
std::atomic<float> stickX{0}, stickY{0};

class PkButton final : public Input::ButtonDevice {
public:
    explicit PkButton(int bit) : bit(bit) {}
    bool GetStatus() const override {
        return (buttonBits.load(std::memory_order_relaxed) >> bit) & 1;
    }

private:
    int bit;
};

class PkButtonFactory final : public Input::Factory<Input::ButtonDevice> {
public:
    std::unique_ptr<Input::ButtonDevice> Create(const Common::ParamPackage& params) override {
        return std::make_unique<PkButton>(params.Get("code", 0));
    }
};

class PkStick final : public Input::AnalogDevice {
public:
    std::tuple<float, float> GetStatus() const override {
        return {stickX.load(std::memory_order_relaxed), stickY.load(std::memory_order_relaxed)};
    }
};

class PkStickFactory final : public Input::Factory<Input::AnalogDevice> {
public:
    std::unique_ptr<Input::AnalogDevice> Create(const Common::ParamPackage&) override {
        return std::make_unique<PkStick>();
    }
};

// ---- The run loop's state ----------------------------------------------------------------------------------------

std::mutex runMutex;                       // one game at a time
std::atomic<bool> stopRun{false};
std::atomic<bool> paused{false};
std::atomic<bool> booting{false};          // run() holds surfaceMutex through the boot: touch() skips meanwhile
std::mutex pauseMutex;
std::condition_variable pauseCv;

// States are taken / loaded between two RunLoop calls on the game thread: requests wait here.
std::mutex requestMutex;
std::string saveStateRequest, loadStateRequest;
std::condition_variable requestDone;
bool requestOk = false;
bool requestPending = false;

bool initialized = false;

#include "pk_n3ds_profile.h" // nothing but in a profiling build

// Reads of the game's memory, also between two RunLoop calls (the companion's sample: a consistent copy).
struct ReadJob {
    std::vector<std::pair<u32, u32>> ranges; // address, length
    std::vector<u8> out;
    // Non-zero: instead of ranges, the names of the modules (CROs) loaded after this static module (CRS), its header's
    // "next" chain, joined by '\n' into [modules].
    u32 moduleRoot = 0;
    std::string modules;
    // Written before anything is read (debug builds' pokes: N3dsNative.writeMemory).
    std::vector<std::pair<u32, std::vector<u8>>> writes;
    bool pending = false, ok = false;
};

// A module chain's names (see ReadJob::moduleRoot): each CRO header holds its name's address at +0x84 and the next
// module's at +0x88 once loaded; the CRS's own "next" starts the list. At most 32, every read checked.
std::string moduleNames(Core::System& system, Kernel::Process& process, u32 root) {
    auto& mem = system.Memory();
    const auto valid = [&](u32 a) { return mem.IsValidVirtualAddress(process, a); };
    std::string out;
    if (!valid(root + 0x8C) || mem.Read32(root + 0x80) != 0x304F5243) return out; // "CRO0"
    u32 a = mem.Read32(root + 0x88);
    for (int n = 0; n < 32 && a != 0 && valid(a + 0x8C); n++) {
        const u32 name = mem.Read32(a + 0x84);
        std::string nm;
        for (u32 i = 0; i < 48 && valid(name + i); i++) {
            const char c = static_cast<char>(mem.Read8(name + i));
            if (c < 0x20 || c > 0x7E) break; // the end, or not a name

            nm += c;
        }
        if (!out.empty()) out += '\n';
        out += nm;
        a = mem.Read32(a + 0x88);
    }
    return out;
}
ReadJob readJob;
// One read job at a time: callers (the companion's sampler, the scene probe) queue here, not on readJob itself.
std::mutex readCallers;

// CHEATS: the codes wanted now (each cheat's lines joined by newlines), given to Azahar's own cheat engine on the game's
// thread, between two frames. Kept across boots: every run() puts them on its game.
std::mutex cheatMutex;
std::vector<std::string> cheatCodes;
std::atomic_bool cheatsChanged{false};
constexpr const char* OUR_CHEAT = "pokedaisy"; // marks ours beside any the user folder's own file holds

void applyCheats(Core::System& system) {
    if (!cheatsChanged.exchange(false)) return;
    std::vector<std::string> codes;
    {
        std::scoped_lock lock(cheatMutex);
        codes = cheatCodes;
    }
    auto& engine = system.CheatEngine();
    for (std::size_t i = engine.GetCheats().size(); i-- > 0;) {
        if (engine.GetCheats()[i]->GetComments() == OUR_CHEAT) engine.RemoveCheat(i);
    }
    for (const auto& code : codes) {
        auto cheat = std::make_shared<Cheats::GatewayCheat>(OUR_CHEAT, code, OUR_CHEAT);
        cheat->SetEnabled(true);
        engine.AddCheat(std::move(cheat));
    }
    PKLOG("cheats: %zu on", codes.size());
}

void runReads(Core::System& system) {
    std::unique_lock lock(requestMutex);
    if (!readJob.pending) return;
    auto process = system.Kernel().GetCurrentProcess();
    readJob.ok = process != nullptr;
    readJob.out.clear();
    readJob.modules.clear();
    if (process) {
        for (const auto& [addr, data] : readJob.writes)
            if (system.Memory().IsValidVirtualAddress(*process, addr) &&
                system.Memory().IsValidVirtualAddress(*process, addr + static_cast<u32>(data.size()) - 1))
                system.Memory().WriteBlock(*process, addr, data.data(), data.size());
    }
    readJob.writes.clear();
    if (readJob.moduleRoot != 0) {
        if (process) readJob.modules = moduleNames(system, *process, readJob.moduleRoot);
        readJob.pending = false;
        requestDone.notify_all();
        return;
    }
    for (const auto& [addr, len] : readJob.ranges) {
        const size_t at = readJob.out.size();
        readJob.out.resize(at + len);
        if (process) system.Memory().ReadBlock(*process, addr, readJob.out.data() + at, len);
    }
    readJob.pending = false;
    requestDone.notify_all();
}

// A state can't hold the game's async work (a file read on a worker thread: AsyncWakeUpCallback can't be serialized):
// Azahar's own loop waits for it, and so do we, for at most this many passes of the run loop (~2 s). A paused game runs
// those passes too (settlePaused): RESUME GAMES' state is asked for right after the pause (HOME, sleep), and skipped
// there the last one stayed, still matching the save: the game opened where the player had been long before.
constexpr int ASYNC_WAITS = 120;
int asyncWaits = 0; // the game's thread only; over 0 = a request waits for that work

// A paused game is running those passes: a surface that goes away meanwhile gets a stand-in at once (setSurface), since a
// frame that meets a dead one never ends (standIns). Under surfaceMutex.
bool settling = false;

// Before each pass: whether a paused game may run it, both its windows having a surface to draw on.
bool settlePaused() {
    std::scoped_lock lock(surfaceMutex);
    settling = asyncWaits > 0;
    if (!settling) return false;
    for (int i = 0; i < 2; i++) {
        if (!windows[i] || surfaces[i]) continue;
        giveStandIn(i);
        if (surfaces[i]) continue;
        asyncWaits = ASYNC_WAITS; // nothing to draw on: no state this time
        return settling = false;
    }
    return true;
}

// Loading a state shuts the system down and starts it again (Core::System::serialize), the renderer with it, and that one
// makes its Vulkan surface from the window there is at that moment. Like the boot, it needs one that can't go away
// meanwhile: the surface lock is held through it, and a window whose surface is gone (the screen turning, HOME, a lock
// screen, as a resume state loads) gets a stand-in, until setSurface() brings the real one. Without it Vulkan was handed
// no window at all and the app closed (Crashlytics 8aa8dc86, 1.7.1 beta 3 to 1.7.2: SIGSEGV in libvulkan.so).
bool loadStateOnSurfaces(Core::System& system, std::vector<u8> buffer) {
    struct Booting { // touch() skips meanwhile, as during run()'s boot
        Booting() { booting = true; }
        ~Booting() { booting = false; }
    } skipTouches;
    std::scoped_lock lock(surfaceMutex);
    for (int i = 0; i < 2; i++) {
        if (!windows[i] || surfaces[i]) continue;
        PKLOG("state load: surface %d is gone, a stand-in until it's back", i);
        giveStandIn(i);
        if (!surfaces[i]) return false; // nothing to draw on: the state isn't loaded, the game goes on
    }
    return system.LoadStateBuffer(std::move(buffer));
}

void runRequests(Core::System& system) {
    std::unique_lock lock(requestMutex);
    if (!requestPending) return;
    bool ok = false;
    if (system.KernelRunning() && system.Kernel().AreAsyncOperationsPending()) {
        // Let RunLoop finish it, paused or not. Waited out: no state this time - a state taken now threw boost's
        // archive_exception and aborted the app (Crashlytics, 1.7.0 beta 1: 15 crashes, 5 players, the resume state on
        // HOME / sleep).
        if (++asyncWaits < ASYNC_WAITS) return;
        PKLOG("state request skipped: the game's async work is still running");
    } else try {
        if (!saveStateRequest.empty()) {
            const std::vector<u8> buffer = system.SaveStateBuffer();
            if (FILE* f = std::fopen((saveStateRequest + ".tmp").c_str(), "wb")) {
                ok = std::fwrite(buffer.data(), 1, buffer.size(), f) == buffer.size();
                ok = (std::fclose(f) == 0) && ok;
                ok = ok && std::rename((saveStateRequest + ".tmp").c_str(), saveStateRequest.c_str()) == 0;
            }
        } else if (!loadStateRequest.empty()) {
            std::vector<u8> buffer;
            if (FILE* f = std::fopen(loadStateRequest.c_str(), "rb")) {
                std::fseek(f, 0, SEEK_END);
                buffer.resize(std::ftell(f));
                std::fseek(f, 0, SEEK_SET);
                ok = std::fread(buffer.data(), 1, buffer.size(), f) == buffer.size();
                std::fclose(f);
            }
            ok = ok && loadStateOnSurfaces(system, std::move(buffer));
        }
    } catch (const std::exception& e) {
        // Anything else a state can't hold: the request fails, the game goes on.
        PKLOG("state request failed: %s", e.what());
        ok = false;
    }
    asyncWaits = 0;
    saveStateRequest.clear(), loadStateRequest.clear();
    requestOk = ok, requestPending = false;
    requestDone.notify_all();
}

bool request(bool save, const std::string& path) {
    std::unique_lock lock(requestMutex);
    // A lost GPU: a state would hold whatever the dead device left in the cache's surfaces, not the game.
    if (!Core::System::GetInstance().IsPoweredOn() || Vulkan::DeviceLost()) return false;
    (save ? saveStateRequest : loadStateRequest) = path;
    requestPending = true;
    pauseCv.notify_all(); // a paused game still serves requests
    requestDone.wait(lock, [] { return !requestPending || stopRun; });
    return !requestPending && requestOk;
}

} // namespace

extern "C" {

// "<status>\t<program id hex>\t<title>": status is Loader::ResultStatus (0 = Success, 8 = ErrorEncrypted, ...); the id
// and title are empty when the cart couldn't be read that far. null when no loader knows the file at all.
JNIEXPORT jstring JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_probe(JNIEnv* env, jclass, jstring path) {
    std::unique_ptr<Loader::AppLoader> loader = Loader::GetLoader(nativePath(fromJava(env, path)));
    if (!loader) return nullptr;
    u64 programId = 0;
    const Loader::ResultStatus status = loader->ReadProgramId(programId);
    std::string title;
#ifdef PK_N3DS_RF
    if (status == Loader::ResultStatus::Success) loader->ReadTitle(title, false); // the cart's own, not an update's
#else
    if (status == Loader::ResultStatus::Success) loader->ReadTitle(title);
#endif
    char id[17] = "";
    if (status == Loader::ResultStatus::Success) snprintf(id, sizeof id, "%016llx", (unsigned long long)programId);
    const std::string out = std::to_string(static_cast<int>(status)) + "\t" + id + "\t" + title;
    return env->NewStringUTF(out.c_str());
}

// Once per process, before anything else: Azahar's folders (its emulated SD card and NAND, config, shader caches) under
// userDir, its log to logcat, the input devices, every system module emulated (no console files), Vulkan.
// utils: com.pokedaisy.app.n3ds.N3dsAndroidUtils, whose getUserDirectory() is userDir (set by the caller first).
JNIEXPORT jboolean JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_init(JNIEnv* env, jclass, jstring userDir,
                                                                      jclass utils) {
    if (initialized) return JNI_TRUE;
    const std::string dir = fromJava(env, userDir);
    AndroidUtils::InitJNI(env, static_cast<jclass>(env->NewGlobalRef(utils)));
    FileUtil::SetUserPath(); // first: Azahar sets its paths once; on Android they're "/..." under the user folder
#ifdef PK_N3DS_RF
    // Azahar RF builds its pipelines its own way: its shader caches stay apart from Azahar's (the saves are shared).
    std::string rfShaders = FileUtil::GetUserPath(FileUtil::UserPath::UserDir) + "shaders-rf";
#ifdef PK_N3DS_PROFILE
    if (const std::string own = pkProfileProperty("shaders"); !own.empty()) rfShaders += "-" + own;
#endif
    rfShaders += "/";
    FileUtil::CreateFullPath(rfShaders);
    FileUtil::UpdateUserPath(FileUtil::UserPath::ShaderDir, rfShaders);
#endif
    Common::Log::Initialize();
    Common::Log::Start();
    Common::Log::Filter filter;
#ifdef PK_N3DS_PROFILE
    filter.ParseFilterString("*:Info"); // the hitch tracker's summaries (<user folder>/log/azahar_log.txt)
#else
    filter.ParseFilterString("*:Warning");
#endif
    Common::Log::SetGlobalFilter(filter);
#if defined(PK_N3DS_PROFILE) && defined(PK_N3DS_RF)
    Common::Diagnostics::LoadControlFile(); // <user folder>/diag.txt: "comparison=off" for steady numbers
#endif

    Settings::values.graphics_api = Settings::GraphicsAPI::Vulkan;
    Settings::values.use_cpu_jit = true;
    Settings::values.is_new_3ds = true;   // more CPU for the game: Pokemon X / Y run on both
    Settings::values.use_disk_shader_cache = true;
    Settings::values.async_shader_compilation = true;
    Settings::values.frame_limit = 100;
    Settings::values.output_type = AudioCore::SinkType::Auto;
    for (int i = 0; i < Settings::NativeButton::NumButtons; i++)
        Settings::values.current_input_profile.buttons[i] = "engine:pk,code:" + std::to_string(i);
    Settings::values.current_input_profile.analogs[Settings::NativeAnalog::CirclePad] = "engine:pk";
    Settings::values.current_input_profile.touch_device = "engine:emu_window";
    for (const auto& module : Service::service_module_map) Settings::values.lle_modules[module.name] = false;
    Input::RegisterFactory<Input::ButtonDevice>("pk", std::make_shared<PkButtonFactory>());
    Input::RegisterFactory<Input::AnalogDevice>("pk", std::make_shared<PkStickFactory>());

    vulkanLibrary = std::make_shared<Common::DynamicLibrary>(dlopen("libvulkan.so", RTLD_NOW));
    initialized = true;
    PKLOG("init: user dir %s", dir.c_str());
    return JNI_TRUE;
}

// The main (0) or second (1) surface, null when it went away.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setSurface(JNIEnv* env, jclass, jint which,
                                                                        jobject surface) {
    if (which < 0 || which > 1) return;
    std::scoped_lock lock(surfaceMutex);
    if (surfaces[which]) ANativeWindow_release(surfaces[which]);
    if (standIns[which]) oldStandIns.push_back(std::exchange(standIns[which], nullptr));
    surfaces[which] = surface ? ANativeWindow_fromSurface(env, surface) : nullptr;
    surfaceCv.notify_all();
    if (windows[which] && windows[which]->SetSurface(surfaces[which]) && surfaces[which]) tellRenderer(which);
    if (windows[which] && !surfaces[which] && settling && paused) giveStandIn(which);
}

// Boots path and runs it on this thread until stop(); returns Core::System::ResultStatus (0 = stopped normally), or
// RESULT_DEVICE_LOST when the GPU driver gave up on the device (the app says so and writes no resume state).
constexpr jint RESULT_DEVICE_LOST = 100;
JNIEXPORT jint JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_run(JNIEnv* env, jclass, jstring jpath,
                                                                 jint oneSurfaceLayout, jboolean useSecond) {
    std::scoped_lock runLock(runMutex);
    const std::string path = nativePath(fromJava(env, jpath));
    auto& system = Core::System::GetInstance();
    stopRun = false;
    paused = false;
    asyncWaits = 0;
    Vulkan::ClearDeviceLost(); // a new device for this game
    // The surface lock is held through the boot (as Azahar's own front end does): a surface released meanwhile (the
    // screen waking, a lock screen closing) would leave Vulkan making its swapchain from a window that's gone. Vulkan
    // can't make one from no window either: wait for the main one, up to a few seconds.
    booting = true; // before the lock: a touch() never queues behind the boot
    std::unique_lock surfaceLock(surfaceMutex);
    if (!surfaceCv.wait_for(surfaceLock, std::chrono::seconds(5), [] { return surfaces[0] != nullptr || stopRun; }) ||
        stopRun) {
        booting = false;
        PKLOG("no surface to draw on: not started");
        return static_cast<jint>(Core::System::ResultStatus::ErrorNotInitialized);
    }
    // The second surface only when this game's session booted with one. A stopped session's views never clear their
    // slots (the next game may own them by then), so [1] can still hold the last game's touch screen, long destroyed:
    // a game started on one surface built its second window on that and Vulkan refused it (Crashlytics, 1.7.0: a
    // SIGTRAP in CreateSurface as 3DS games started on the Thor, 9 players).
    const bool two = useSecond && surfaces[1] != nullptr;
    // Two surfaces: the top screen alone on the main one, the touch screen alone on the second. One: both, the way the
    // app asks (DS LAYOUT's SIDE BY SIDE / LARGE + SMALL / STACKED as Azahar's SideScreen / LargeScreen / Default).
    Settings::values.layout_option = two ? Settings::LayoutOption::SingleScreen
                                         : static_cast<Settings::LayoutOption>(std::clamp(oneSurfaceLayout, 0, 3));
    Settings::values.secondary_display_layout = Settings::SecondaryDisplayLayout::BottomScreenOnly;
    Settings::values.swap_screen = false;
    wideTwoSurfaces = two;
    windows[1] = two ? std::make_unique<PkWindow>(surfaces[1], true) : nullptr;
    windows[0] = std::make_unique<PkWindow>(surfaces[0], false);
    applyWide();
#ifdef PK_N3DS_PROFILE
    pkProfileSettings();
#endif
    FileUtil::SetCurrentRomPath(path);
    Frontend::RegisterDefaultApplets(system);
    system.ApplySettings();
    const auto status = system.Load(*windows[0], path, windows[1].get());
    if (status != Core::System::ResultStatus::Success) {
        PKLOG("load failed: %d %s", static_cast<int>(status), system.GetStatusDetails().c_str());
        windows[0].reset(), windows[1].reset();
        booting = false;
        return static_cast<jint>(status);
    }
    booting = false;
    rendererUp = true;
    surfaceLock.unlock();
    u64 programId = 0;
    system.GetAppLoader().ReadProgramId(programId);
    system.GPU().ApplyPerProgramSettings(programId);
    std::atomic_bool stopLoading{false};
    system.GPU().Renderer().Rasterizer()->LoadDefaultDiskResources(stopLoading, nullptr);
    system.RegisterCoreLoopThreadId();
    PKLOG("running %016llx", static_cast<unsigned long long>(programId));

    cheatsChanged = true; // the engine's list may be another game's
    jint result = 0;
    auto lastPerf = std::chrono::steady_clock::now();
    while (!stopRun) {
        if (Vulkan::DeviceLost()) {
            PKLOG("the GPU driver lost the device: the game stops");
            result = RESULT_DEVICE_LOST;
            break;
        }
        runRequests(system);
        runReads(system);
        applyCheats(system);
#ifdef PK_N3DS_PROFILE
        pkProfileTick(system);
#endif
        if (paused && !settlePaused()) {
            std::unique_lock lock(pauseMutex);
            // Polled as well: a request's notify can come between this check and the wait.
            pauseCv.wait_for(lock, std::chrono::milliseconds(50), [] {
                std::scoped_lock r(requestMutex);
                return !paused || stopRun || requestPending || readJob.pending;
            });
            continue;
        }
        Core::System::ResultStatus r;
        try {
            r = system.RunLoop();
        } catch (const std::exception& e) {
            // A Vulkan call the device-lost checks don't cover throws out of the frame (vk::DeviceLostError): end the
            // game like a lost device rather than taking the app down. Anything else is still a crash.
            // vk::DeviceLostError's what() ends in its result's name ("...: ErrorDeviceLost"); this target can't name
            // the type, so the flag may not be set yet when one comes from a call the patch doesn't check.
            if (!Vulkan::DeviceLost() && std::strstr(e.what(), "ErrorDeviceLost")) Vulkan::SetDeviceLost("run loop");
            if (!Vulkan::DeviceLost()) throw;
            PKLOG("run loop threw after the device was lost: %s", e.what());
            result = RESULT_DEVICE_LOST;
            break;
        }
        // The speed line every 5 s (logcat pokedaisy/n3ds): what to read first when a game runs slow.
#ifndef PK_N3DS_PROFILE // (pkProfileTick takes the counters itself)
        if (const auto now = std::chrono::steady_clock::now(); now - lastPerf > std::chrono::seconds(5)) {
            lastPerf = now;
            const auto stats = system.GetAndResetPerfStats();
            PKLOG("perf: game %.1f fps, system %.1f fps, speed %.0f%%, frame: gpu %.1f ms swap %.1f ms svc %.1f ms "
                  "ipc %.1f ms rest %.1f ms",
                  stats.game_fps, stats.system_fps, stats.emulation_speed * 100, stats.time_gpu * 1000,
                  stats.time_swap * 1000, stats.time_hle_svc * 1000, stats.time_hle_ipc * 1000,
                  stats.time_remaining * 1000);
        }
#endif
        if (r == Core::System::ResultStatus::Success) continue;
        if (r == Core::System::ResultStatus::ShutdownRequested) break;
        PKLOG("run loop: %d %s", static_cast<int>(r), system.GetStatusDetails().c_str());
        result = static_cast<jint>(r);
        break;
    }
    {
        std::scoped_lock lock(requestMutex);
        // A state asked for as the game ended was never taken: not the last one's answer (the app would then mark the
        // older state as made over the save as it is now).
        if (requestPending) requestOk = false;
        requestPending = false;
        readJob.pending = false;
        requestDone.notify_all();
    }
    {
        // stop() may not have got here yet: what it would do for the shutdown, and from now on nobody calls the renderer.
        std::scoped_lock lock(surfaceMutex);
        settling = false;
        standInsForShutdown();
        rendererUp = false;
    }
    system.Shutdown();
    std::scoped_lock lock(surfaceMutex);
    windows[0].reset(), windows[1].reset();
    dropStandIns();
    PKLOG("stopped");
    return result;
}

JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_stop(JNIEnv*, jclass) {
    stopRun = true;
    {
        std::scoped_lock lock(surfaceMutex);
        standInsForShutdown();
    }
    surfaceCv.notify_all();
    pauseCv.notify_all();
    requestDone.notify_all();
}

JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setPaused(JNIEnv*, jclass, jboolean p) {
    paused = p;
    pauseCv.notify_all();
}

// The 3DS buttons as Settings::NativeButton bits (A 0, B 1, X 2, Y 3, UP 4, DOWN 5, LEFT 6, RIGHT 7, L 8, R 9,
// START 10, SELECT 11, ZL 14, ZR 15, HOME 16).
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setButtons(JNIEnv*, jclass, jint bits) {
    buttonBits = static_cast<u32>(bits);
}

// The circle pad, -1..1 each way, up positive.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setStick(JNIEnv*, jclass, jfloat x, jfloat y) {
    stickX = std::clamp(x, -1.f, 1.f);
    stickY = std::clamp(y, -1.f, 1.f);
}

// A touch on the main (0) or second (1) surface, in that surface's pixels; Azahar maps it to the touch screen where it
// drew it (a touch outside the touch screen is ignored).
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_touch(JNIEnv*, jclass, jint which, jint x, jint y,
                                                                   jint action) {
    // From the UI thread: never waits out a boot (run() holds the lock through it, and there's no screen to touch yet).
    if (booting) return;
    std::scoped_lock lock(surfaceMutex);
    if (which < 0 || which > 1 || !windows[which]) return;
    auto& w = *windows[which];
    const unsigned ux = static_cast<unsigned>(std::max(x, 0)), uy = static_cast<unsigned>(std::max(y, 0));
    if (action == 0) w.TouchPressed(ux, uy);
    else if (action == 1) w.TouchMoved(ux, uy);
    else w.TouchReleased();
}

JNIEXPORT jboolean JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_saveState(JNIEnv* env, jclass, jstring path) {
    return request(true, fromJava(env, path)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jboolean JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_loadState(JNIEnv* env, jclass, jstring path) {
    return request(false, fromJava(env, path)) ? JNI_TRUE : JNI_FALSE;
}

// The 3D picture's resolution, a multiple of the 3DS's own (1 = 400 x 240 on top); 0 = the window's size. Takes effect
// on the next boot.
// EXPAND (the top screen widened to the main surface when it shows it alone) and BATTLE ZOOM's zoom wanted now (1 = the
// game's own; the session sets it in a battle). Any thread.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setWide(JNIEnv*, jclass, jboolean expand, jfloat zoom) {
    wideExpand = expand == JNI_TRUE;
    wideZoom = std::clamp(static_cast<float>(zoom), 1.f, 2.f);
    applyWide();
}

// How much wider than 5:3 the top screen is shown now (1 = not widened).
JNIEXPORT jfloat JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_wideFactor(JNIEnv*, jclass) {
    return wideShown.load();
}

JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setResolution(JNIEnv*, jclass, jint factor) {
    Settings::values.resolution_factor = static_cast<u32>(std::clamp(factor, 0, 10));
}

// A texture pack for the game about to boot (N3dsTexturePack: PNGs under <user folder>/load/textures/<program id>/):
// Azahar swaps in each texture whose hash a file there names. Loaded as the game asks for them, on worker threads, so
// a boot doesn't wait on a pack of thousands of files. Takes effect on the next boot.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setCustomTextures(JNIEnv*, jclass, jboolean on) {
    Settings::values.custom_textures = on == JNI_TRUE;
    Settings::values.preload_textures = false;
    Settings::values.async_custom_loading = true;
    Settings::values.dump_textures = false;
}

// The game's memory: ranges as (address, length) pairs, copied one after another between two frames; null without a game.
// Blocks until the game thread has done it (a frame at most), so never from the UI thread.
JNIEXPORT jbyteArray JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_readMemory(JNIEnv* env, jclass, jintArray jranges) {
    const jsize n = env->GetArrayLength(jranges);
    std::vector<jint> r(n);
    env->GetIntArrayRegion(jranges, 0, n, r.data());
    std::vector<u8> out;
    {
        std::scoped_lock caller(readCallers);
        std::unique_lock lock(requestMutex);
        if (!Core::System::GetInstance().IsPoweredOn() || stopRun) return nullptr;
        readJob.ranges.clear();
        readJob.moduleRoot = 0;
        for (jsize i = 0; i + 1 < n; i += 2)
            readJob.ranges.emplace_back(static_cast<u32>(r[i]), static_cast<u32>(std::clamp(r[i + 1], 0, 1 << 20)));
        readJob.pending = true;
        pauseCv.notify_all();
        requestDone.wait(lock, [] { return !readJob.pending || stopRun; });
        if (readJob.pending || !readJob.ok) return nullptr;
        out.swap(readJob.out);
    }
    jbyteArray result = env->NewByteArray(static_cast<jsize>(out.size()));
    env->SetByteArrayRegion(result, 0, static_cast<jsize>(out.size()), reinterpret_cast<const jbyte*>(out.data()));
    return result;
}

// Speed in percent of real time; 0 = as fast as it goes.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setSpeed(JNIEnv*, jclass, jint percent) {
    Settings::values.frame_limit = static_cast<double>(std::max(percent, 0));
}

// SOUND > GAME VOLUME / MUTE GAME: Azahar's volume slider in thousandths (0 = silent), which its output cubes (N3dsNative.kt's n3dsVolume).
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setVolume(JNIEnv*, jclass, jint thousandths) {
    Settings::values.volume = static_cast<float>(std::clamp(thousandths, 0, 1000)) / 1000.0f;
}

// CHEATS: every cheat that's on, its code lines joined by newlines ("XXXXXXXX YYYYYYYY"); empty = none. Any thread, also
// before a boot: the running game takes them before its next frame.
JNIEXPORT void JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_setCheats(JNIEnv* env, jclass, jobjectArray jcodes) {
    std::vector<std::string> codes;
    const jsize n = env->GetArrayLength(jcodes);
    for (jsize i = 0; i < n; i++) {
        auto s = static_cast<jstring>(env->GetObjectArrayElement(jcodes, i));
        codes.push_back(fromJava(env, s));
        env->DeleteLocalRef(s);
    }
    {
        std::scoped_lock lock(cheatMutex);
        cheatCodes = std::move(codes);
    }
    cheatsChanged = true;
}

// Frames presented on the main surface so far, and the game's frames a second (Azahar's own measure).
// Never waits: run() holds surfaceMutex through a game's boot (seconds for a big cart's first one), and the start cover
// polls this on the UI thread (Omega Ruby's first boot on the RP6 froze the app into an ANR). Mid-boot: the last count.
std::atomic<jlong> lastFrames{0};
JNIEXPORT jlong JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_frames(JNIEnv*, jclass) {
    std::unique_lock lock(surfaceMutex, std::try_to_lock);
    if (!lock.owns_lock()) return lastFrames.load();
    const jlong n = windows[0] ? static_cast<jlong>(windows[0]->frames.load()) : 0;
    lastFrames = n;
    return n;
}

JNIEXPORT jdouble JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_gameFps(JNIEnv*, jclass) {
    auto& system = Core::System::GetInstance();
    if (!system.IsPoweredOn() || !system.perf_stats) return 0;
    return system.perf_stats->GetLastStats().game_fps;
}

} // extern "C"

// ---- Screenshots (a state's thumbnail) ----------------------------------------------------------------------------

// Azahar writes a screenshot into its buffer at the next frame it presents, on the game thread; the buffer stays ours
// (global) so one that lands after the caller gave up writes into live memory. One at a time, as Azahar allows.
std::mutex shotMutex;
std::condition_variable shotCv;
std::vector<u32> shotBuf;
bool shotDone = false;
bool shotInvert = false;

// The top screen of the next frame at [w] x [h] (ARGB, top row first); null without a running game, while another
// screenshot is still pending, or when no frame came within a second (a paused game). Blocks: never the UI thread.
extern "C" JNIEXPORT jintArray JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_screenshot(JNIEnv* env, jclass, jint w, jint h,
                                                                             jboolean bottom) {
    if (w <= 0 || h <= 0 || w > 4096 || h > 4096) return nullptr;
    // EXPAND: the top screen drawn as shown (widened), the middle [w] columns kept, so a picture keeps its proportions.
    const float widen = bottom == JNI_TRUE ? 1.f : wideShown.load();
    const jint sw = std::min<jint>(4096, static_cast<jint>(w * widen + 0.5f));
    const jint cut = (sw - w) / 2;
    auto& system = Core::System::GetInstance();
    std::unique_lock lock(shotMutex);
    {
        std::scoped_lock r(requestMutex);
        if (!system.IsPoweredOn() || stopRun || paused) return nullptr;
        auto& renderer = system.GPU().Renderer();
        if (renderer.IsScreenshotPending()) return nullptr;
        shotBuf.assign(static_cast<size_t>(sw) * h, 0);
        shotDone = false;
        renderer.RequestScreenshot(
            shotBuf.data(),
            [](bool invertY) {
                std::scoped_lock l(shotMutex);
                shotInvert = invertY;
                shotDone = true;
                shotCv.notify_all();
            },
            Layout::SingleFrameLayout(static_cast<u32>(sw), static_cast<u32>(h), bottom == JNI_TRUE, false));
    }
    if (!shotCv.wait_for(lock, std::chrono::seconds(1), [] { return shotDone; })) return nullptr;
    std::vector<jint> out(static_cast<size_t>(w) * h);
    for (jint y = 0; y < h; y++) {
        const size_t from = static_cast<size_t>(shotInvert ? h - 1 - y : y) * sw + cut;
        for (jint x = 0; x < w; x++)
            out[static_cast<size_t>(y) * w + x] = static_cast<jint>(shotBuf[from + x] | 0xFF000000u);
    }
    jintArray result = env->NewIntArray(static_cast<jsize>(out.size()));
    env->SetIntArrayRegion(result, 0, static_cast<jsize>(out.size()), out.data());
    return result;
}

// The names of the modules loaded after the static module whose header is at [root] (ReadJob::moduleRoot), one per
// line; null without a game. Blocks for a frame at most: never the UI thread.
extern "C" JNIEXPORT jstring JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_modules(JNIEnv* env, jclass, jint root) {
    std::string out;
    {
        std::scoped_lock caller(readCallers);
        std::unique_lock lock(requestMutex);
        if (!Core::System::GetInstance().IsPoweredOn() || stopRun) return nullptr;
        readJob.ranges.clear();
        readJob.moduleRoot = static_cast<u32>(root);
        readJob.pending = true;
        pauseCv.notify_all();
        requestDone.wait(lock, [] { return !readJob.pending || stopRun; });
        readJob.moduleRoot = 0;
        if (readJob.pending || !readJob.ok) return nullptr;
        out.swap(readJob.modules);
    }
    return env->NewStringUTF(out.c_str());
}

// Debug builds: [data] written at [addr] in the game's memory between two frames (finding things on a device). Blocks
// for a frame at most; false without a game.
extern "C" JNIEXPORT jboolean JNICALL Java_com_pokedaisy_app_n3ds_N3dsNative_writeMemory(JNIEnv* env, jclass, jint addr,
                                                                                    jbyteArray jdata) {
    const jsize n = env->GetArrayLength(jdata);
    std::vector<u8> data(static_cast<size_t>(n));
    env->GetByteArrayRegion(jdata, 0, n, reinterpret_cast<jbyte*>(data.data()));
    std::scoped_lock caller(readCallers);
    std::unique_lock lock(requestMutex);
    if (!Core::System::GetInstance().IsPoweredOn() || stopRun || n == 0) return JNI_FALSE;
    readJob.ranges.clear();
    readJob.moduleRoot = 0;
    readJob.writes.clear();
    readJob.writes.emplace_back(static_cast<u32>(addr), std::move(data));
    readJob.pending = true;
    pauseCv.notify_all();
    requestDone.wait(lock, [] { return !readJob.pending || stopRun; });
    return readJob.pending ? JNI_FALSE : JNI_TRUE;
}

// ---- The one exported function: N3dsNative's methods registered to this library ---------------------------------

#ifdef PK_N3DS_RF
#define PK_N3DS_BIND Java_com_pokedaisy_app_n3ds_N3dsNative_bindAzaharRf
#else
#define PK_N3DS_BIND Java_com_pokedaisy_app_n3ds_N3dsNative_bindAzahar
#endif

#define PK_N3DS_FN(name) reinterpret_cast<void*>(&Java_com_pokedaisy_app_n3ds_N3dsNative_##name)

extern "C" JNIEXPORT jboolean JNICALL PK_N3DS_BIND(JNIEnv* env, jclass cls) {
    static const JNINativeMethod methods[] = {
        {"probe", "(Ljava/lang/String;)Ljava/lang/String;", PK_N3DS_FN(probe)},
        {"init", "(Ljava/lang/String;Ljava/lang/Class;)Z", PK_N3DS_FN(init)},
        {"setSurface", "(ILandroid/view/Surface;)V", PK_N3DS_FN(setSurface)},
        {"run", "(Ljava/lang/String;IZ)I", PK_N3DS_FN(run)},
        {"stop", "()V", PK_N3DS_FN(stop)},
        {"setPaused", "(Z)V", PK_N3DS_FN(setPaused)},
        {"setButtons", "(I)V", PK_N3DS_FN(setButtons)},
        {"setStick", "(FF)V", PK_N3DS_FN(setStick)},
        {"touch", "(IIII)V", PK_N3DS_FN(touch)},
        {"saveState", "(Ljava/lang/String;)Z", PK_N3DS_FN(saveState)},
        {"loadState", "(Ljava/lang/String;)Z", PK_N3DS_FN(loadState)},
        {"setWide", "(ZF)V", PK_N3DS_FN(setWide)},
        {"wideFactor", "()F", PK_N3DS_FN(wideFactor)},
        {"setResolution", "(I)V", PK_N3DS_FN(setResolution)},
        {"setCustomTextures", "(Z)V", PK_N3DS_FN(setCustomTextures)},
        {"readMemory", "([I)[B", PK_N3DS_FN(readMemory)},
        {"setSpeed", "(I)V", PK_N3DS_FN(setSpeed)},
        {"setVolume", "(I)V", PK_N3DS_FN(setVolume)},
        {"setCheats", "([Ljava/lang/String;)V", PK_N3DS_FN(setCheats)},
        {"frames", "()J", PK_N3DS_FN(frames)},
        {"gameFps", "()D", PK_N3DS_FN(gameFps)},
        {"screenshot", "(IIZ)[I", PK_N3DS_FN(screenshot)},
        {"writeMemory", "(I[B)Z", PK_N3DS_FN(writeMemory)},
        {"modules", "(I)Ljava/lang/String;", PK_N3DS_FN(modules)},
    };
    if (env->RegisterNatives(cls, methods, sizeof methods / sizeof methods[0]) != JNI_OK) {
        env->ExceptionClear();
        PKLOG("bind: RegisterNatives failed");
        return JNI_FALSE;
    }
    return JNI_TRUE;
}
