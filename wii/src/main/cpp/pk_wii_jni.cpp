// libpk_wii.so: PokeDaisy's front end to Dolphin (third_party/dolphin, its core libraries only), for the app's
// com.pokedaisy.app.wii.WiiNative. Dolphin's own Android app (Source/Android) isn't used: the companion needs the
// game's memory, and our app has none of Dolphin's Java classes (dolphin-pokedaisy.patch keeps Dolphin from looking
// them up). native-capture/wii_dump is the same front end on the Mac, headless.
//
// Threads: run() is the host thread (Dolphin's own CPU / GPU threads run under it) and blocks until stop(); the rest
// are called from any thread. The Wii Remote is driven through Dolphin's input overrider (Touch/InputOverrider), the
// API Dolphin's own touch pad uses, so the app's controls never reach Dolphin's controller backends.

#include <jni.h>

#include <android/log.h>
#include <android/native_window_jni.h>

#include <atomic>
#include <condition_variable>
#include <cstring>
#include <mutex>
#include <string>
#include <thread>
#include <vector>

#include "AudioCommon/Mixer.h"
#include "AudioCommon/SoundStream.h"
#include "Common/CommonTypes.h"
#include "Common/Event.h"
#include "Common/FileUtil.h"
#include "Common/Logging/LogManager.h"
#include "Common/MsgHandler.h"
#include "Common/WindowSystemInfo.h"
#include "Core/Boot/Boot.h"
#include "Core/BootManager.h"
#include "Core/Config/MainSettings.h"
#include "Core/Config/SYSCONFSettings.h"
#include "Core/Config/WiimoteSettings.h"
#include "Core/Core.h"
#include "Core/DolphinAnalytics.h"
#include "Core/FreeLookManager.h"
#include "Core/HW/GBAPad.h"
#include "Core/HW/GCKeyboard.h"
#include "Core/HW/GCPad.h"
#include "Core/HW/Memmap.h"
#include "Core/HW/Wiimote.h"
#include "Core/HW/WiimoteEmu/WiimoteEmu.h"
#include "InputCommon/ControllerEmu/ControlGroup/ControlGroup.h"
#include "InputCommon/ControllerEmu/Setting/NumericSetting.h"
#include "Core/HotkeyManager.h"
#include "Core/Host.h"
#include "Core/Movie.h"
#include "Core/State.h"
#include "Core/System.h"
#include "DiscIO/DiscExtractor.h"
#include "DiscIO/Enums.h"
#include "DiscIO/Filesystem.h"
#include "DiscIO/Volume.h"
#include "InputCommon/ControllerInterface/ControllerInterface.h"
#include "InputCommon/ControllerInterface/Touch/InputOverrider.h"
#include "UICommon/UICommon.h"
#include "VideoCommon/Present.h"

#define LOG_TAG "pokedaisy/wii"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

extern "C" void PokeDaisy_IDCacheSetJavaVM(JavaVM* vm);  // dolphin-pokedaisy.patch

namespace
{
namespace Touch = ciface::Touch;

std::mutex s_surface_lock;
std::condition_variable s_surface_cv;
ANativeWindow* s_surface = nullptr;
Common::Event s_host_event;  // Dolphin's host jobs are waiting (Host_Message)
std::atomic<bool> s_stop{false};
std::atomic<bool> s_booting{false};

Core::System& Sys() { return Core::System::GetInstance(); }

bool OnAlert(const char* caption, const char* text, bool yes_no, Common::MsgType)
{
  LOGW("%s: %s", caption, text);
  // A question is answered yes (nobody is there to ask), but not "try again?": a file that can't be opened asked it
  // in a loop for good, the game thread with it, and the app froze (2026-11-29, a save Dolphin couldn't open).
  if (yes_no && text && std::strstr(text, "another attempt")) return false;
  // Nor the same question over and over.
  static std::string last;
  static int repeats = 0;
  const std::string now = text ? text : "";
  repeats = now == last ? repeats + 1 : 0;
  last = now;
  return !(yes_no && repeats >= 3);
}

// WiiNative.Button's bits, the remote's own D-pad (the app turns it for sideways play).
constexpr Touch::ControlID kButtons[] = {
    Touch::WIIMOTE_A_BUTTON,    Touch::WIIMOTE_B_BUTTON,     Touch::WIIMOTE_ONE_BUTTON,
    Touch::WIIMOTE_TWO_BUTTON,  Touch::WIIMOTE_PLUS_BUTTON,  Touch::WIIMOTE_MINUS_BUTTON,
    Touch::WIIMOTE_HOME_BUTTON, Touch::WIIMOTE_DPAD_UP,      Touch::WIIMOTE_DPAD_DOWN,
    Touch::WIIMOTE_DPAD_LEFT,   Touch::WIIMOTE_DPAD_RIGHT,
};

std::string JString(JNIEnv* env, jstring s)
{
  if (!s)
    return {};
  const char* chars = env->GetStringUTFChars(s, nullptr);
  std::string out(chars);
  env->ReleaseStringUTFChars(s, chars);
  return out;
}

// Keep in step with the app's WiiGameActivity (its POINT_* fit) and wii_dump / pk_wii.
constexpr double POINTER_YAW_DEGREES = 40;
constexpr double POINTER_PITCH_DEGREES = 32;
// The emulated pointer's reach (the Wii Remote's Point group): no vertical offset and a wider turn than Dolphin's defaults
// (10 cm, 25 / 20 degrees), so an aim of -1..1 covers the whole picture and a little past it. With the defaults the top
// fifth of Battle Revolution's screen needed an aim past 1 (the hub's top row lost the pointer). Dolphin reloads the
// controllers' settings as a game starts: called after the boot.
void SetPointerReach()
{
  auto* ir = Wiimote::GetWiimoteGroup(0, WiimoteEmu::WiimoteGroup::Point);
  for (auto& setting : ir->numeric_settings)
  {
    auto* value = dynamic_cast<ControllerEmu::NumericSetting<double>*>(setting.get());
    if (!value)
      continue;
    const std::string name = setting->GetININame();
    if (name == "Vertical Offset")
      value->SetValue(0);
    else if (name == "Total Yaw")
      value->SetValue(POINTER_YAW_DEGREES);
    else if (name == "Total Pitch")
      value->SetValue(POINTER_PITCH_DEGREES);
  }
}

bool CopyFromGame(u32 addr, u8* out, u32 len)
{
  auto& memory = Sys().GetMemory();
  for (u32 i = 0; i < len; ++i)
  {
    const u32 phys = (addr + i) & 0x1FFFFFFF;
    if (phys < memory.GetRamSizeReal())
      out[i] = memory.GetRAM()[phys];
    else if (phys >= 0x10000000 && phys - 0x10000000 < memory.GetExRamSizeReal())
      out[i] = memory.GetEXRAM()[phys - 0x10000000];
    else
      return false;
  }
  return true;
}

}  // namespace

// ---- what Dolphin's core asks of its front end ----

std::vector<std::string> Host_GetPreferredLocales() { return {}; }
void Host_PPCSymbolsChanged() {}
void Host_PPCBreakpointsChanged() {}
bool Host_UIBlocksControllerState() { return false; }
void Host_Message(HostMessageID id)
{
  if (id == HostMessageID::WMUserJobDispatch || id == HostMessageID::WMUserStop)
    s_host_event.Set();
}
void Host_UpdateTitle(const std::string&) {}
void Host_UpdateDisasmDialog() {}
void Host_JitCacheInvalidation() {}
void Host_JitProfileDataWiped() {}
void Host_RequestRenderWindowSize(int, int) {}
bool Host_RendererHasFocus() { return true; }
bool Host_RendererHasFullFocus() { return true; }
bool Host_RendererIsFullscreen() { return true; }
bool Host_TASInputHasFocus() { return false; }
void Host_YieldToUI() {}
void Host_TitleChanged() {}
void Host_UpdateDiscordClientID(const std::string&) {}
bool Host_UpdateDiscordPresenceRaw(const std::string&, const std::string&, const std::string&,
                                   const std::string&, const std::string&, const std::string&,
                                   const int64_t, const int64_t, const int, const int)
{
  return false;
}
std::unique_ptr<GBAHostInterface> Host_CreateGBAHost(std::weak_ptr<HW::GBA::Core>) { return nullptr; }

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM* vm, void*)
{
  PokeDaisy_IDCacheSetJavaVM(vm);
  return JNI_VERSION_1_6;
}

#define FN(name) Java_com_pokedaisy_app_wii_WiiNative_##name

// Once per process: Dolphin's user folder (its NAND, states, config) and its Sys folder (game settings, shaders),
// copied out of the APK by the app.
JNIEXPORT jboolean JNICALL FN(init)(JNIEnv* env, jclass, jstring user_dir, jstring sys_dir, jboolean debug_log)
{
  File::SetSysDirectory(JString(env, sys_dir));
  UICommon::SetUserDirectory(JString(env, user_dir));
  UICommon::CreateDirectories();
  Common::RegisterMsgAlertHandler(&OnAlert);
  // Dolphin's analytics (never sent: built without them) still ask the device's details through this on Android.
  DolphinAnalytics::AndroidSetGetValFunc([](std::string) { return std::string(); });
  UICommon::Init();
  // Debug builds: Dolphin's own log (warnings and up, every type) into logcat.
  if (debug_log)
  {
    auto* logs = Common::Log::LogManager::GetInstance();
    logs->SetConfigLogLevel(Common::Log::LogLevel::LWARNING);
    for (int t = 0; t < static_cast<int>(Common::Log::LogType::NUMBER_OF_LOGS); ++t)
      logs->SetEnable(static_cast<Common::Log::LogType>(t), true);
    logs->EnableListener(Common::Log::LogListener::CONSOLE_LISTENER, true);
  }

  // Sound comes out of the mixer through audio() into the app's own track; the clock is the device's.
  Config::SetBase(Config::MAIN_AUDIO_BACKEND, std::string("No Audio Output"));
  Config::SetBase(Config::MAIN_DSP_HLE, true);
  Config::SetBase(Config::MAIN_CPU_THREAD, true);
  Config::SetBase(Config::MAIN_WIIMOTE_CONTINUOUS_SCANNING, false);
  Config::SetBase(Config::GetInfoForWiimoteSource(0), WiimoteSource::Emulated);
  Config::SetBase(Config::SYSCONF_WIDESCREEN, true);

  // UICommon::InitControllers' steps but GCAdapter::Init: on Android that looks up Dolphin's own GCAdapter Java class
  // (no USB GameCube adapter here; its rumble reset at boot and its shutdown do nothing when none was found).
  g_controller_interface.Initialize(WindowSystemInfo(WindowSystemType::Android, nullptr, nullptr, nullptr));
  Pad::Initialize();
  Pad::InitializeGBA();
  Keyboard::Initialize();
  Wiimote::Initialize(Wiimote::InitializeMode::DO_NOT_WAIT_FOR_WIIMOTES);
  HotkeyManagerEmu::Initialize();
  FreeLook::Initialize();
  Touch::RegisterWiiInputOverrider(0);
  for (auto id : kButtons)
    Touch::SetControlState(0, id, 0);
  Touch::SetControlState(0, Touch::WIIMOTE_IR_X, 0);
  Touch::SetControlState(0, Touch::WIIMOTE_IR_Y, 2);  // past the gate: no pointer
  LOGI("init: Dolphin ready");
  return JNI_TRUE;
}

// "gameId\tplatform\ttitle" for a disc Dolphin reads (platform: 0 GameCube, 2 Wii), else null.
JNIEXPORT jstring JNICALL FN(probe)(JNIEnv* env, jclass, jstring path)
{
  auto volume = DiscIO::CreateVolume(JString(env, path));
  if (!volume)
    return nullptr;
  const std::string out = volume->GetGameID() + "\t" +
                          std::to_string(static_cast<int>(volume->GetVolumeType())) + "\t" +
                          volume->GetInternalName();
  return env->NewStringUTF(out.c_str());
}

// A file of the disc's game partition ("menu_face.fsys"), read whole; null when the disc or the file isn't there or is
// past [max_bytes]. For the companion's art, read from the player's own disc (PbrArt), never bundled.
JNIEXPORT jbyteArray JNICALL FN(readDiscFile)(JNIEnv* env, jclass, jstring disc, jstring file, jint max_bytes)
{
  auto volume = DiscIO::CreateVolume(JString(env, disc));
  if (!volume)
    return nullptr;
  const DiscIO::Partition partition = volume->GetGamePartition();
  const DiscIO::FileSystem* fs = volume->GetFileSystem(partition);
  if (!fs)
    return nullptr;
  const auto info = fs->FindFileInfo(JString(env, file));
  if (!info || info->IsDirectory() || info->GetSize() > static_cast<u64>(max_bytes))
    return nullptr;
  std::vector<u8> buffer(info->GetSize());
  if (DiscIO::ReadFile(*volume, partition, info.get(), buffer.data(), buffer.size()) != buffer.size())
    return nullptr;
  jbyteArray out = env->NewByteArray(static_cast<jsize>(buffer.size()));
  env->SetByteArrayRegion(out, 0, static_cast<jsize>(buffer.size()), reinterpret_cast<const jbyte*>(buffer.data()));
  return out;
}

JNIEXPORT void JNICALL FN(setSurface)(JNIEnv* env, jclass, jobject surface)
{
  if (!surface)
  {
    // Running on without a surface crashes the renderer: pause until one comes back.
    while (s_booting.load())
      std::this_thread::sleep_for(std::chrono::milliseconds(1));
    if (Core::GetState(Sys()) == Core::State::Running)
      Core::SetState(Sys(), Core::State::Paused);
  }
  std::lock_guard guard(s_surface_lock);
  if (s_surface)
  {
    if (g_presenter)
      g_presenter->ChangeSurface(nullptr);
    ANativeWindow_release(s_surface);
    s_surface = nullptr;
  }
  if (surface)
  {
    s_surface = ANativeWindow_fromSurface(env, surface);
    if (g_presenter)
      g_presenter->ChangeSurface(s_surface);
  }
  s_surface_cv.notify_all();
}

// Boots the disc and runs it until stop(): 0 after a stop, 1 when it didn't boot.
JNIEXPORT jint JNICALL FN(run)(JNIEnv* env, jclass, jstring path)
{
  s_stop = false;
  auto boot = BootParameters::GenerateFromFile(JString(env, path));
  if (!boot)
    return 1;
  std::unique_lock guard(s_surface_lock);
  s_surface_cv.wait(guard, [] { return s_surface != nullptr || s_stop.load(); });
  if (s_stop)
    return 0;
  s_booting = true;
  const WindowSystemInfo wsi(WindowSystemType::Android, nullptr, s_surface, s_surface);
  const bool booted = BootManager::BootCore(Sys(), std::move(boot), wsi);
  while (booted && Core::GetState(Sys()) == Core::State::Starting)
    std::this_thread::sleep_for(std::chrono::milliseconds(25));
  s_booting = false;
  guard.unlock();
  if (!booted)
    return 1;
  SetPointerReach();
  LOGI("run: booted");
  while (Core::IsRunning(Sys()))
  {
    s_host_event.WaitFor(std::chrono::milliseconds(100));
    Core::HostDispatchJobs(Sys());
  }
  Core::Shutdown(Sys());
  LOGI("run: stopped");
  return 0;
}

JNIEXPORT void JNICALL FN(stop)(JNIEnv*, jclass)
{
  s_stop = true;
  s_surface_cv.notify_all();
  Core::Stop(Sys());
  s_host_event.Set();
}

JNIEXPORT void JNICALL FN(setPaused)(JNIEnv*, jclass, jboolean paused)
{
  if (Core::IsRunning(Sys()))
    Core::SetState(Sys(), paused ? Core::State::Paused : Core::State::Running);
}

JNIEXPORT void JNICALL FN(setButtons)(JNIEnv*, jclass, jint bits)
{
  for (size_t i = 0; i < std::size(kButtons); ++i)
    Touch::SetControlState(0, kButtons[i], (bits >> i) & 1 ? 1.0 : 0.0);
}

// The pointer, -1..1 each way (0, 0 the middle, y up); on = false takes it off the screen.
JNIEXPORT void JNICALL FN(setPointer)(JNIEnv*, jclass, jfloat x, jfloat y, jboolean on)
{
  Touch::SetControlState(0, Touch::WIIMOTE_IR_X, on ? x : 0);
  Touch::SetControlState(0, Touch::WIIMOTE_IR_Y, on ? y : 2);
}

// Percent of real time; 0 = flat out.
JNIEXPORT void JNICALL FN(setSpeed)(JNIEnv*, jclass, jint percent)
{
  Config::SetCurrent(Config::MAIN_EMULATION_SPEED, percent / 100.0f);
}

JNIEXPORT void JNICALL FN(saveState)(JNIEnv* env, jclass, jstring path)
{
  State::SaveAs(Sys(), JString(env, path));
}

JNIEXPORT void JNICALL FN(loadState)(JNIEnv* env, jclass, jstring path)
{
  State::LoadAs(Sys(), JString(env, path));
}

JNIEXPORT jlong JNICALL FN(frames)(JNIEnv*, jclass)
{
  return static_cast<jlong>(Sys().GetMovie().GetCurrentFrame());
}

// The game's memory: (address, length) pairs, copied one after another; null without a game or for an address outside
// MEM1 / MEM2. Read while the game runs: a struct can be caught mid-write (the companion reads again next sample).
JNIEXPORT jbyteArray JNICALL FN(readMemory)(JNIEnv* env, jclass, jintArray ranges)
{
  if (!Core::IsRunning(Sys()))
    return nullptr;
  const jsize n = env->GetArrayLength(ranges);
  std::vector<jint> r(n);
  env->GetIntArrayRegion(ranges, 0, n, r.data());
  size_t total = 0;
  for (jsize i = 1; i < n; i += 2)
    total += static_cast<u32>(r[i]);
  std::vector<u8> out(total);
  size_t at = 0;
  for (jsize i = 0; i + 1 < n; i += 2)
  {
    if (!CopyFromGame(static_cast<u32>(r[i]), out.data() + at, static_cast<u32>(r[i + 1])))
      return nullptr;
    at += static_cast<u32>(r[i + 1]);
  }
  jbyteArray result = env->NewByteArray(static_cast<jsize>(total));
  env->SetByteArrayRegion(result, 0, static_cast<jsize>(total), reinterpret_cast<const jbyte*>(out.data()));
  return result;
}

// Up to out.length / 2 stereo frames of the game's sound (16-bit, interleaved) at sampleRate(); the frames written.
JNIEXPORT jint JNICALL FN(audio)(JNIEnv* env, jclass, jshortArray out)
{
  auto* stream = Sys().GetSoundStream();
  if (!stream || !stream->GetMixer())
    return 0;
  const jsize len = env->GetArrayLength(out);
  std::vector<s16> buf(len);
  const size_t frames = stream->GetMixer()->Mix(buf.data(), len / 2);
  env->SetShortArrayRegion(out, 0, static_cast<jsize>(frames * 2), buf.data());
  return static_cast<jint>(frames);
}

JNIEXPORT jint JNICALL FN(sampleRate)(JNIEnv*, jclass)
{
  auto* stream = Sys().GetSoundStream();
  return stream && stream->GetMixer() ? static_cast<jint>(stream->GetMixer()->GetSampleRate()) : 48000;
}

}  // extern "C"
