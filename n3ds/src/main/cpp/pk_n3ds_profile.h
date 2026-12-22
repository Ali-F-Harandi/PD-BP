// Measuring a 3DS game on a device, in a profiling build only (`-Ppokedaisy.n3dsProfile=true`; never in a release): the
// run loop calls pkProfileTick between two RunLoop passes, which follows system properties set with adb, so one scene can
// be loaded again and again with one setting changed at a time, and writes the speed to a file (some firmwares drop
// every log line of an app below an error). docs/plans/weak-devices.md has the recipe.
//
//   debug.pokedaisy.n3ds.set      "name=value,name=value" (pkProfileSet's names), applied when it changes
//   debug.pokedaisy.n3ds.state    "save:NAME:N" / "load:NAME:N": a state in <user folder>/log/NAME.state, N to repeat one
//   debug.pokedaisy.n3ds.keys     3DS buttons held, as Settings::NativeButton bits in hex; "0" lets go
//   debug.pokedaisy.n3ds.stick    "x,y", each -1..1
//   debug.pokedaisy.n3ds.shaders  a name: RF's shader caches in "shaders-rf-NAME" (a new name: as on a first start)
//
// <user folder>/log/perf.txt gets a line a second: time, speed %, the game's and the display's frames a second.
#pragma once

// Included inside pk_n3ds_jni.cpp's namespace: its own includes are up there.
#ifdef PK_N3DS_PROFILE
std::string pkProfileProperty(const char* name) {
    char value[PROP_VALUE_MAX]{};
    return __system_property_get((std::string("debug.pokedaisy.n3ds.") + name).c_str(), value) > 0 ? value : "";
}

void pkProfileSet(const std::string& name, double v) {
    auto& s = Settings::values;
    const bool on = v != 0;
    if (name == "speed") s.frame_limit = v;
    else if (name == "res") s.resolution_factor = static_cast<decltype(s.resolution_factor.GetValue())>(v);
    else if (name == "mul") s.shaders_accurate_mul = on;
    else if (name == "clock") s.cpu_clock_percentage = static_cast<s32>(v);
    else if (name == "new") s.is_new_3ds = on;
    else if (name == "right") s.disable_right_eye_render = !on;
    else if (name == "vsync") s.use_vsync = on;
    else if (name == "realtimeaudio") s.enable_realtime_audio = on;
    else if (name == "stretch") s.enable_audio_stretching = on;
#ifdef PK_N3DS_RF
    else if (name == "bottom") s.bottom_resolution_factor = static_cast<float>(v);
    else if (name == "dup") s.use_skip_duplicate_frames = on;
    else if (name == "dynres") s.dynamic_resolution = on;
    else if (name == "nce") s.use_native_execution = on;
    else if (name == "dump") s.dump_textures = on;
    else if (name == "jit") s.use_cpu_jit = on;
    else if (name == "standin") s.stand_in_shaders = static_cast<Settings::StandInShaders>(static_cast<int>(v));
#endif
    else PKLOG("profile: no setting %s", name.c_str());
}

// "a=1,b=2", each set. Also read once before the boot, for what only a start reads.
void pkProfileSettings() {
    static std::string last;
    const std::string now = pkProfileProperty("set");
    if (now == last) return;
    last = now;
    for (size_t at = 0; at < now.size();) {
        const size_t end = std::min(now.find(',', at), now.size());
        const std::string item = now.substr(at, end - at);
        if (const size_t eq = item.find('='); eq != std::string::npos)
            pkProfileSet(item.substr(0, eq), std::strtod(item.c_str() + eq + 1, nullptr));
        at = end + 1;
    }
}

void pkProfileTick(Core::System& system) {
    using Clock = std::chrono::steady_clock;
    static Clock::time_point nextLook{}, lastLine = Clock::now();
    static std::string lastState = pkProfileProperty("state");
    const auto now = Clock::now();
    if (now < nextLook) return;
    nextLook = now + std::chrono::milliseconds(50);

    const std::string before = pkProfileProperty("set");
    static std::string applied = before;
    if (before != applied) {
        applied = before;
        pkProfileSettings();
        system.ApplySettings();
    }
    static bool held = false;
    const std::string keys = pkProfileProperty("keys"), stick = pkProfileProperty("stick");
    if (!keys.empty() && (held || keys != "0")) {
        buttonBits = static_cast<u32>(std::strtoul(keys.c_str(), nullptr, 16));
        held = keys != "0";
    }
    static bool tilted = false;
    if (!stick.empty() && (tilted || stick != "0,0")) {
        float x = 0, y = 0;
        std::sscanf(stick.c_str(), "%f,%f", &x, &y);
        stickX = x, stickY = y;
        tilted = stick != "0,0";
    }
    const std::string dir = FileUtil::GetUserPath(FileUtil::UserPath::LogDir);
    const std::string state = pkProfileProperty("state");
    if (state != lastState) {
        lastState = state;
        const bool save = state.starts_with("save:"), load = state.starts_with("load:");
        if (save || load) {
            const std::string name = state.substr(5, state.find(':', 5) - 5);
            const std::string path = dir + name + ".state";
            bool ok = false;
            try {
                if (save) {
                    const auto buffer = system.SaveStateBuffer();
                    FileUtil::IOFile f(path, "wb");
                    ok = f.WriteBytes(buffer.data(), buffer.size()) == buffer.size();
                } else {
                    FileUtil::IOFile f(path, "rb");
                    std::vector<u8> buffer(f.GetSize());
                    ok = f.ReadBytes(buffer.data(), buffer.size()) == buffer.size() &&
                         system.LoadStateBuffer(std::move(buffer));
                }
            } catch (const std::exception& e) {
                LOG_ERROR(Frontend, "profile state: {}", e.what());
            }
            LOG_ERROR(Frontend, "profile {} {}: {}", save ? "saved" : "loaded", name, ok);
            lastLine = Clock::now();
            system.GetAndResetPerfStats();
        }
    }
    if (now - lastLine >= std::chrono::seconds(1)) {
        lastLine = now;
        const auto p = system.GetAndResetPerfStats();
        FileUtil::IOFile f(dir + "perf.txt", "ab");
        const std::string line = fmt::format(
            "{:.1f} speed {:.0f} game {:.1f} system {:.1f} gpu {:.2f} swap {:.2f} svc {:.2f} ipc {:.2f} rest {:.2f}\n",
            std::chrono::duration<double>(now.time_since_epoch()).count(), p.emulation_speed * 100, p.game_fps, p.system_fps,
            p.time_gpu * 1000, p.time_swap * 1000, p.time_hle_svc * 1000, p.time_hle_ipc * 1000, p.time_remaining * 1000);
        f.WriteBytes(line.data(), line.size());
    }
}
#endif
