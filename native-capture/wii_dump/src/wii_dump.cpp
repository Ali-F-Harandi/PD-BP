// wii_dump: headless Dolphin for Wii / GameCube fixtures (docs/plans/battle-revolution.md).
//
// nds_dump / n3ds_dump's twin: it links Dolphin's own libraries (third_party/dolphin, built by ../CMakeLists.txt's
// configure), boots a disc with no window, runs it a frame at a time and reads a script from stdin (README.md has the
// commands). The Wii Remote is driven through Dolphin's input overrider, the same API its Android app's touch pad uses,
// so the app can share these calls.

#include <algorithm>
#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <map>
#include <mutex>
#include <sstream>
#include <string>
#include <thread>
#include <vector>

#include "Common/CommonTypes.h"
#include "Common/Logging/LogManager.h"
#include "Common/WindowSystemInfo.h"
#include "Core/Boot/Boot.h"
#include "Core/BootManager.h"
#include "Core/Config/MainSettings.h"
#include "Core/Config/SYSCONFSettings.h"
#include "Core/Config/WiimoteSettings.h"
#include "Core/Core.h"
#include "Core/HW/Memmap.h"
#include "Core/HW/Wiimote.h"
#include "Core/HW/WiimoteEmu/WiimoteEmu.h"
#include "InputCommon/ControllerEmu/ControlGroup/ControlGroup.h"
#include "InputCommon/ControllerEmu/Setting/NumericSetting.h"
#include "Core/Host.h"
#include "Core/Movie.h"
#include "Core/PowerPC/MMU.h"
#include "Core/State.h"
#include "Core/System.h"
#include "InputCommon/ControllerInterface/Touch/InputOverrider.h"
#include "UICommon/UICommon.h"
#include "VideoCommon/FrameDumper.h"

// ---- what Dolphin's core asks of its front end (MainNoGUI.cpp's set, all no-ops here) ----

std::vector<std::string> Host_GetPreferredLocales() { return {}; }
void Host_PPCSymbolsChanged() {}
void Host_PPCBreakpointsChanged() {}
bool Host_UIBlocksControllerState() { return false; }
void Host_Message(HostMessageID) {}
void Host_UpdateTitle(const std::string&) {}
void Host_UpdateDisasmDialog() {}
void Host_JitCacheInvalidation() {}
void Host_JitProfileDataWiped() {}
void Host_RequestRenderWindowSize(int, int) {}
bool Host_RendererHasFocus() { return true; }
bool Host_RendererHasFullFocus() { return true; }
bool Host_RendererIsFullscreen() { return false; }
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

namespace
{
namespace Touch = ciface::Touch;

std::mutex s_lock;
std::condition_variable s_changed;
Core::State s_state = Core::State::Uninitialized;
u64 s_steps = 0;  // frames stepped by this tool

Core::System& Sys() { return Core::System::GetInstance(); }

// Waits on the core's state, letting the host jobs it posts run meanwhile (state changes finish there).
bool WaitFor(Core::State wanted, int ms)
{
  const auto end = std::chrono::steady_clock::now() + std::chrono::milliseconds(ms);
  while (std::chrono::steady_clock::now() < end)
  {
    Core::HostDispatchJobs(Sys());
    std::unique_lock lk(s_lock);
    if (s_state == wanted)
      return true;
    s_changed.wait_for(lk, std::chrono::milliseconds(5));
  }
  return false;
}

// One presented frame: Dolphin's frame advance (paused before and after).
bool Step()
{
  {
    std::lock_guard lk(s_lock);
    s_state = Core::State::Running;  // cleared by the callback when it pauses again
  }
  Core::DoFrameStep(Sys());
  if (!WaitFor(Core::State::Paused, 60000))
  {
    std::fprintf(stderr, "frame step timed out\n");
    return false;
  }
  s_steps++;
  return true;
}

// ---- the Wii Remote, held sideways (D-pad on the left) or upright ----

// Screen directions on a sideways remote: its D-pad's up points left.
const std::map<std::string, std::vector<Touch::ControlID>> kKeys = {
    {"UP", {Touch::WIIMOTE_DPAD_RIGHT}},   {"DOWN", {Touch::WIIMOTE_DPAD_LEFT}},
    {"LEFT", {Touch::WIIMOTE_DPAD_UP}},    {"RIGHT", {Touch::WIIMOTE_DPAD_DOWN}},
    {"WUP", {Touch::WIIMOTE_DPAD_UP}},     {"WDOWN", {Touch::WIIMOTE_DPAD_DOWN}},
    {"WLEFT", {Touch::WIIMOTE_DPAD_LEFT}}, {"WRIGHT", {Touch::WIIMOTE_DPAD_RIGHT}},
    {"A", {Touch::WIIMOTE_A_BUTTON}},      {"B", {Touch::WIIMOTE_B_BUTTON}},
    {"1", {Touch::WIIMOTE_ONE_BUTTON}},    {"2", {Touch::WIIMOTE_TWO_BUTTON}},
    {"PLUS", {Touch::WIIMOTE_PLUS_BUTTON}}, {"MINUS", {Touch::WIIMOTE_MINUS_BUTTON}},
    {"HOME", {Touch::WIIMOTE_HOME_BUTTON}},
};

const Touch::ControlID kAllButtons[] = {
    Touch::WIIMOTE_A_BUTTON,     Touch::WIIMOTE_B_BUTTON,      Touch::WIIMOTE_ONE_BUTTON,
    Touch::WIIMOTE_TWO_BUTTON,   Touch::WIIMOTE_PLUS_BUTTON,   Touch::WIIMOTE_MINUS_BUTTON,
    Touch::WIIMOTE_HOME_BUTTON,  Touch::WIIMOTE_DPAD_UP,       Touch::WIIMOTE_DPAD_DOWN,
    Touch::WIIMOTE_DPAD_LEFT,    Touch::WIIMOTE_DPAD_RIGHT,
};

// The pointer: off the screen unless `point` aims it (-1..1 each way, 0 0 the middle).
double s_irX = 0, s_irY = 0;
bool s_pointing = false;

void ApplyPointer()
{
  if (s_pointing)
  {
    Touch::SetControlState(0, Touch::WIIMOTE_IR_X, s_irX);
    Touch::SetControlState(0, Touch::WIIMOTE_IR_Y, s_irY);
  }
  else
  {
    // Past the gate's edge: the game sees no pointer.
    Touch::SetControlState(0, Touch::WIIMOTE_IR_X, 0);
    Touch::SetControlState(0, Touch::WIIMOTE_IR_Y, 2);
  }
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

bool Hold(const std::string& spec)
{
  for (auto id : kAllButtons)
    Touch::SetControlState(0, id, 0);
  if (spec == "NONE")
    return true;
  std::stringstream ss(spec);
  std::string key;
  while (std::getline(ss, key, ','))
  {
    std::transform(key.begin(), key.end(), key.begin(), ::toupper);
    auto it = kKeys.find(key);
    if (it == kKeys.end())
    {
      std::fprintf(stderr, "unknown key %s\n", key.c_str());
      return false;
    }
    for (auto id : it->second)
      Touch::SetControlState(0, id, 1);
  }
  return true;
}

// ---- memory: virtual addresses (0x80000000 MEM1, 0x90000000 MEM2), read through the MMU ----

bool ReadVirt(u32 addr, void* out, u32 len)
{
  auto& memory = Sys().GetMemory();
  u8* dst = static_cast<u8*>(out);
  for (u32 i = 0; i < len; ++i)
  {
    const u32 a = addr + i;
    const u32 phys = a & 0x1FFFFFFF;
    if (phys < memory.GetRamSizeReal())
      dst[i] = memory.GetRAM()[phys];
    else if (phys >= 0x10000000 && phys - 0x10000000 < memory.GetExRamSizeReal())
      dst[i] = memory.GetEXRAM()[phys - 0x10000000];
    else
      return false;
  }
  return true;
}

bool WriteVirt(u32 addr, const void* in, u32 len)
{
  auto& memory = Sys().GetMemory();
  const u8* src = static_cast<const u8*>(in);
  for (u32 i = 0; i < len; ++i)
  {
    const u32 phys = (addr + i) & 0x1FFFFFFF;
    if (phys < memory.GetRamSizeReal())
      memory.GetRAM()[phys] = src[i];
    else if (phys >= 0x10000000 && phys - 0x10000000 < memory.GetExRamSizeReal())
      memory.GetEXRAM()[phys - 0x10000000] = src[i];
    else
      return false;
  }
  return true;
}

u32 Be(const u8* p, int n)
{
  u32 v = 0;
  for (int i = 0; i < n; ++i)
    v = v << 8 | p[i];
  return v;
}

void WriteFile(const std::string& path, const u8* data, size_t size)
{
  std::ofstream f(path, std::ios::binary);
  f.write(reinterpret_cast<const char*>(data), size);
}

u32 Num(const std::string& s) { return static_cast<u32>(std::stoul(s, nullptr, 0)); }

// A screenshot is taken by the frame dumper at the next presented frame.
bool Shot(const std::string& path)
{
  std::error_code ec;
  std::filesystem::remove(path, ec);
  g_frame_dumper->SaveScreenshot(std::filesystem::absolute(path).string());
  for (int i = 0; i < 4 && !std::filesystem::exists(path); ++i)
    Step();
  for (int i = 0; i < 200 && !std::filesystem::exists(path); ++i)
    std::this_thread::sleep_for(std::chrono::milliseconds(10));
  return std::filesystem::exists(path);
}

void Usage()
{
  std::fprintf(stderr,
               "usage: wii_dump DISC USERDIR [--video Metal|OGL|Software|Null] [--state FILE] < script\n");
}

}  // namespace

int main(int argc, char** argv)
{
  if (argc < 3)
  {
    Usage();
    return 1;
  }
  const std::string disc = argv[1];
  const std::string user = argv[2];
#ifdef __APPLE__
  std::string video = "Metal";
#else
  std::string video = "Software Renderer";
#endif
  std::optional<std::string> boot_state;
  for (int i = 3; i < argc; ++i)
  {
    if (!std::strcmp(argv[i], "--video") && i + 1 < argc)
      video = argv[++i];
    else if (!std::strcmp(argv[i], "--state") && i + 1 < argc)
      boot_state = argv[++i];
    else
    {
      Usage();
      return 1;
    }
  }
  if (video == "Software")
    video = "Software Renderer";

  UICommon::SetUserDirectory(user);
  UICommon::Init();

  // WII_DUMP_LOG=N: Dolphin's log to stderr at level N (1 notice: the game's own OSReport lines, 2 errors,
  // 3 warnings, 4 info), every log type on.
  if (const char* level = std::getenv("WII_DUMP_LOG"))
  {
    auto* logs = Common::Log::LogManager::GetInstance();
    logs->SetConfigLogLevel(static_cast<Common::Log::LogLevel>(std::atoi(level)));
    for (int t = 0; t < static_cast<int>(Common::Log::LogType::NUMBER_OF_LOGS); ++t)
      logs->SetEnable(static_cast<Common::Log::LogType>(t), true);
    logs->EnableListener(Common::Log::LogListener::CONSOLE_LISTENER, true);
  }

  // Same every run: one CPU thread, the clock fixed, no sound out, no speed limit, Wii set to 16:9 English.
  Config::SetCurrent(Config::MAIN_CPU_THREAD, false);
  Config::SetCurrent(Config::MAIN_GFX_BACKEND, video);
  Config::SetCurrent(Config::MAIN_EMULATION_SPEED, 0.0f);
  Config::SetCurrent(Config::MAIN_DSP_HLE, true);
  Config::SetCurrent(Config::MAIN_AUDIO_BACKEND, std::string("No Audio Output"));
  Config::SetCurrent(Config::MAIN_CUSTOM_RTC_ENABLE, true);
  Config::SetCurrent(Config::MAIN_CUSTOM_RTC_VALUE, 1764000000u);  // 2025-11-24
  Config::SetCurrent(Config::SYSCONF_WIDESCREEN, true);
  Config::SetCurrent(Config::SYSCONF_LANGUAGE, 1u);  // English
  Config::SetCurrent(Config::MAIN_WIIMOTE_CONTINUOUS_SCANNING, false);
  Config::SetCurrent(Config::GetInfoForWiimoteSource(0), WiimoteSource::Emulated);

  WindowSystemInfo wsi;
  wsi.type = WindowSystemType::Headless;
  UICommon::InitControllers(wsi);
  Touch::RegisterWiiInputOverrider(0);
  Hold("NONE");
  ApplyPointer();

  auto hook = Core::AddOnStateChangedCallback([](Core::State state) {
    std::lock_guard lk(s_lock);
    s_state = state;
    s_changed.notify_all();
  });

  auto boot = BootParameters::GenerateFromFile(
      disc, BootSessionData(boot_state, DeleteSavestateAfterBoot::No));
  if (!boot || !BootManager::BootCore(Sys(), std::move(boot), wsi))
  {
    std::fprintf(stderr, "could not boot %s\n", disc.c_str());
    return 1;
  }
  if (!WaitFor(Core::State::Running, 60000))
  {
    std::fprintf(stderr, "the core didn't start\n");
    return 1;
  }
  // Pause at once; from here every frame is a step.
  Core::DoFrameStep(Sys());
  WaitFor(Core::State::Paused, 60000);
  SetPointerReach();
  std::printf("booted %s with %s\n", disc.c_str(), video.c_str());
  std::fflush(stdout);

  std::string line;
  while (std::getline(std::cin, line))
  {
    if (auto hash = line.find('#'); hash != std::string::npos)
      line.erase(hash);
    std::stringstream ss(line);
    std::vector<std::string> a;
    for (std::string w; ss >> w;)
      a.push_back(w);
    if (a.empty())
      continue;
    const std::string& c = a[0];
    bool ok = true;
    if (c == "wait" && a.size() == 2)
    {
      for (u32 i = 0, n = Num(a[1]); i < n && ok; ++i)
        ok = Step();
    }
    else if (c == "keys" && a.size() == 2)
      ok = Hold(a[1]);
    else if ((c == "press" && a.size() == 2) || (c == "hold" && a.size() == 3))
    {
      const u32 n = c == "hold" ? Num(a[2]) : 2;
      ok = Hold(a[1]);
      for (u32 i = 0; i < n && ok; ++i)
        ok = Step();
      Hold("NONE");
      for (int i = 0; i < 2 && ok; ++i)
        ok = Step();
    }
    else if (c == "point" && (a.size() == 3 || a.size() == 1))
    {
      s_pointing = a.size() == 3;
      if (s_pointing)
      {
        s_irX = std::stod(a[1]);
        s_irY = std::stod(a[2]);
      }
      ApplyPointer();
    }
    else if (c == "shot" && a.size() == 2)
    {
      ok = Shot(a[1]);
      if (ok)
        std::printf("shot %s\n", a[1].c_str());
    }
    else if (c == "shots" && a.size() == 4)
    {
      const u32 every = Num(a[2]), count = Num(a[3]);
      for (u32 i = 0; i < count && ok; ++i)
      {
        char name[512];
        std::snprintf(name, sizeof name, "%s%04u.png", a[1].c_str(), i);
        ok = Shot(name);
        for (u32 j = 1; j < every && ok; ++j)
          ok = Step();
      }
    }
    else if (c == "dump" && a.size() == 2)
    {
      auto& memory = Sys().GetMemory();
      std::filesystem::create_directories(a[1]);
      WriteFile(a[1] + "/mem1.bin", memory.GetRAM(), memory.GetRamSizeReal());
      if (memory.GetEXRAM())
        WriteFile(a[1] + "/mem2.bin", memory.GetEXRAM(), memory.GetExRamSizeReal());
      std::printf("dumped %s\n", a[1].c_str());
    }
    else if ((c == "peek8" || c == "peek16" || c == "peek32") && a.size() == 2)
    {
      const int n = c == "peek8" ? 1 : c == "peek16" ? 2 : 4;
      u8 b[4];
      ok = ReadVirt(Num(a[1]), b, n);
      if (ok)
        std::printf("%s 0x%08X = 0x%0*X\n", c.c_str(), Num(a[1]), n * 2, Be(b, n));
    }
    else if ((c == "poke8" || c == "poke16" || c == "poke32") && a.size() == 3)
    {
      const int n = c == "poke8" ? 1 : c == "poke16" ? 2 : 4;
      const u32 v = Num(a[2]);
      u8 b[4];
      for (int i = 0; i < n; ++i)
        b[i] = static_cast<u8>(v >> (8 * (n - 1 - i)));
      ok = WriteVirt(Num(a[1]), b, n);
    }
    else if (c == "hex" && (a.size() == 2 || a.size() == 3))
    {
      const u32 addr = Num(a[1]), len = a.size() == 3 ? Num(a[2]) : 0x40;
      std::vector<u8> b(len);
      ok = ReadVirt(addr, b.data(), len);
      for (u32 i = 0; ok && i < len; i += 16)
      {
        std::printf("%08X:", addr + i);
        for (u32 j = i; j < std::min(len, i + 16); ++j)
          std::printf(" %02X", b[j]);
        std::printf("\n");
      }
    }
    else if (c == "search32" && (a.size() == 2 || a.size() == 3))
    {
      const u32 v = Num(a[1]), max = a.size() == 3 ? Num(a[2]) : 64;
      auto& memory = Sys().GetMemory();
      u32 found = 0;
      auto scan = [&](const u8* base, u32 size, u32 virt) {
        for (u32 i = 0; i + 4 <= size && found < max; i += 4)
          if (Be(base + i, 4) == v)
          {
            std::printf("0x%08X\n", virt + i);
            found++;
          }
      };
      scan(memory.GetRAM(), memory.GetRamSizeReal(), 0x80000000);
      if (memory.GetEXRAM())
        scan(memory.GetEXRAM(), memory.GetExRamSizeReal(), 0x90000000);
      std::printf("%u found\n", found);
    }
    else if (c == "savestate" && a.size() == 2)
    {
      State::SaveAs(Sys(), std::filesystem::absolute(a[1]).string());
      ok = Step();
      std::printf("saved %s\n", a[1].c_str());
    }
    else if (c == "loadstate" && a.size() == 2)
    {
      State::LoadAs(Sys(), std::filesystem::absolute(a[1]).string());
      ok = Step();
      std::printf("loaded %s\n", a[1].c_str());
    }
    else if (c == "frames")
      std::printf("frames %llu (VI fields %llu)\n", static_cast<unsigned long long>(s_steps),
                  static_cast<unsigned long long>(Sys().GetMovie().GetCurrentFrame()));
    else if (c == "bench" && a.size() == 2)
    {
      const u32 n = Num(a[1]);
      const auto t0 = std::chrono::steady_clock::now();
      for (u32 i = 0; i < n && ok; ++i)
        ok = Step();
      const double ms =
          std::chrono::duration<double, std::milli>(std::chrono::steady_clock::now() - t0).count();
      std::printf("bench %u frames %.2f ms a frame\n", n, ms / n);
    }
    else if (c == "echo")
      std::printf("%s\n", line.c_str() + line.find("echo") + 5);
    else
    {
      std::fprintf(stderr, "bad command: %s\n", line.c_str());
      ok = false;
    }
    std::fflush(stdout);
    if (!ok)
      std::fprintf(stderr, "failed: %s\n", line.c_str());
  }

  Core::Stop(Sys());
  while (!Core::IsUninitialized(Sys()))
  {
    Core::HostDispatchJobs(Sys());
    std::this_thread::sleep_for(std::chrono::milliseconds(10));
  }
  Core::Shutdown(Sys());
  UICommon::ShutdownControllers();
  UICommon::Shutdown();
  return 0;
}
