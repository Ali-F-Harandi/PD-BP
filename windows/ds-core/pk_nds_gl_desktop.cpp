// See pk_nds_gl.h. The desktop build of the app's GPU renderer: melonDS's OpenGL renderer at 2x to 8x (DS RESOLUTION)
// through a context of our own (a hidden window's WGL one on Windows, an offscreen CGL one on the Mac), and our
// compositor putting the 2D lines over the 3D, EXPAND's margins by their plan. Where pk_nds_gl.cpp uses EGL and a SurfaceTexture, this uses an offscreen framebuffer: frames are read
// back and the core shows them through its own canvas (the frontend's window is the host's, not GL's).
//
// The compositor's colour maths are melonDS's own (its GL compositor and the soft renderer's blends for EXPAND's
// margins, pk_nds_wide.cpp's composed()), in one shader, as the Android path's.
#include "pk_nds_gl.h"
#include "pk_nds_gl_desktop.h"
#include "pk_nds_wide.h"

#include <NDS.h>
#include <GPU.h>
#include <GPU3D_OpenGL.h>
#include <GPU3D_Soft.h>

#ifdef _WIN32
#include <windows.h>
#elif defined(__SWITCH__)
#include <EGL/egl.h> // Mesa's EGL (devkitPro's switch-mesa, which SDL already links): the GL calls are glad's
#include <EGL/eglext.h>
#else
#include <OpenGL/OpenGL.h> // CGL alone: the GL calls are glad's
#include <dlfcn.h>
#endif

#include <algorithm>
#include <chrono>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <vector>

using namespace melonDS;

#ifdef _WIN32
// wglCreateContextAttribsARB (the WGL_ARB_create_context extension): mingw's headers may not carry it.
#ifndef WGL_CONTEXT_MAJOR_VERSION_ARB
#define WGL_CONTEXT_MAJOR_VERSION_ARB 0x2091
#define WGL_CONTEXT_MINOR_VERSION_ARB 0x2092
#define WGL_CONTEXT_PROFILE_MASK_ARB 0x9126
#define WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB 0x00000002
#endif
typedef HGLRC(WINAPI* PfnWglCreateContextAttribs)(HDC, HGLRC, const int*);
#endif

namespace {

constexpr int W = 256, H = 192;

const char* kVS = R"(#version 330 core
in vec2 aPos;
uniform vec4 uWin;   // the window in DS pixels: x, y, w, h
uniform int uFlip;   // 1: the window's row 0 at the image's top, 0: at the target's row 0
out vec2 vDs;
void main()
{
    float fy = uFlip != 0 ? 0.5 - 0.5 * aPos.y : 0.5 + 0.5 * aPos.y;
    vDs = vec2(uWin.x + (0.5 + 0.5 * aPos.x) * uWin.z, uWin.y + fy * uWin.w);
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

const char* kFS = R"(#version 330 core
uniform usampler2D uScreen;   // both screens' 2D lines, melonDS's accelerated layout: 3 x 256 + 1 words a line
uniform sampler2D u3D;        // the frame's 3D (B, G, R, A, as melonDS's renderer writes it)
uniform ivec4 u3DView;        // the screen's (0, 0) at (x, y) in it, w x h DS pixels
uniform int u3DScale;
uniform sampler2D uPlan;      // EXPAND's margins: colour, and what to do there in alpha (PK_NDS_PLAN_*)
uniform ivec4 uPlanRect;      // what it covers: x, y, w, h in DS pixels (w 0: no margins)
uniform int uBoth;            // 1: both screens, rows 0-383 (the 1x copy); 0: the top screen and its margins
uniform ivec3 uBackdrop;      // the margins' compose: the backdrop (6 bits a channel)
uniform ivec4 uBlend;         // BLDCNT, EVA, EVB, the master brightness
uniform ivec2 uFx;            // BLDCNT's brightness up / down where nothing's over the 3D: mode << 14 | EVY, its targets

in vec2 vDs;
out vec4 oColor;

ivec4 Fetch3D(vec2 p)
{
    ivec2 c = ivec2(floor((p + vec2(u3DView.xy)) * float(u3DScale)));
    if (any(lessThan(c, ivec2(0))) || any(greaterThanEqual(c, u3DView.zw * u3DScale))) return ivec4(0);
    return ivec4(texelFetch(u3D, c, 0).bgra * vec4(63.0, 63.0, 63.0, 31.0));
}

ivec4 Brightness(ivec4 pixel, int mode, int evy)
{
    evy = min(evy, 16);
    if (mode == 1) pixel += ((0x3F - pixel) * evy) >> 4;
    else if (mode == 2) pixel -= ((pixel * evy) + 0xF) >> 4;
    return pixel;
}

// melonDS's compositor for screen pixel [ip] (its row [rowBase] + y in uScreen), the 3D read at [p].
ivec4 Screen(ivec2 ip, vec2 p, int rowBase)
{
    ivec4 pixel = ivec4(texelFetch(uScreen, ivec2(ip.x, ip.y + rowBase), 0));
    ivec4 mbright = ivec4(texelFetch(uScreen, ivec2(768, ip.y + rowBase), 0));
    int dispmode = mbright.b & 0x3;
    float xoff = float(mbright.a - ((mbright.b & 0x80) * 2));

    if (dispmode == 1)
    {
        ivec4 val1 = pixel;
        ivec4 val2 = ivec4(texelFetch(uScreen, ivec2(ip.x + 256, ip.y + rowBase), 0));
        ivec4 val3 = ivec4(texelFetch(uScreen, ivec2(ip.x + 512, ip.y + rowBase), 0));
        int compmode = val3.a & 0xF;
        ivec4 _3dpix = compmode <= 4 ? Fetch3D(vec2(p.x + xoff, p.y)) : ivec4(0);

        if (compmode == 4)
        {
            if (_3dpix.a > 0)
            {
                int eva = (_3dpix.a & 0x1F) + 1;
                int evb = 32 - eva;
                val1 = min(((_3dpix * eva) + (val1 * evb) + 0x10) >> 5, 0x3F);
            }
            else val1 = val2;
        }
        else if (compmode == 1)
        {
            if (_3dpix.a > 0)
                val1 = min(((val1 * val3.g) + (_3dpix * val3.b) + 0x8) >> 4, 0x3F);
            else val1 = val2;
        }
        else if (compmode <= 3)
        {
            if (_3dpix.a > 0)
            {
                int evy = val3.g;
                val1 = _3dpix;
                if (compmode == 2) val1 += (((0x3F - val1) * evy) + 0x8) >> 4;
                else if (compmode == 3) val1 -= ((val1 * evy) + 0x7) >> 4;
            }
            else val1 = val2;
        }
        pixel = val1;
    }
    if (dispmode != 0) pixel = Brightness(pixel, mbright.g >> 6, mbright.r & 0x1F);
    return pixel;
}

vec4 Out(ivec3 c)
{
    c = (c << 2) | (c >> 4);
    return vec4(vec3(c) / 255.0, 1.0);
}

// A margin pixel by EXPAND's plan: the 3D under the 2D blended over it, else the 3D's alpha against the backdrop, or a
// battle's 3D over its background, then the master brightness.
vec4 Margin(ivec2 ip, vec2 p)
{
    ivec2 q = ip - uPlanRect.xy;
    if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, uPlanRect.zw))) return vec4(0.0, 0.0, 0.0, 1.0);
    ivec4 plan = ivec4(texelFetch(uPlan, q, 0) * 255.0 + 0.5);
    if (plan.a == 0) return vec4(vec3(plan.rgb) / 255.0, 1.0);
    if (plan.a == 3)
    {
        ivec2 s = ivec2(plan.r | (plan.b << 8), plan.g);
        return Out(Screen(s, vec2(s) + 0.5, 0).rgb);
    }
    ivec4 c3 = Fetch3D(p);
    bool has3D = c3.a > 0;
    int blendCnt = uBlend.x;
    if (plan.a == 4)
    {
        ivec3 c = plan.rgb & 0x3F;
        if (has3D)
        {
            int eva = (c3.a & 0x1F) + 1;
            bool target2 = (blendCnt & ((plan.r & 0x80) != 0 ? 0x1000 : 0x800)) != 0;
            c = target2 && eva < 32 ? min((c3.rgb * eva + c * (32 - eva) + 0x10) >> 5, ivec3(0x3F)) : c3.rgb;
        }
        return Out(Brightness(ivec4(c, 0), uBlend.w >> 14, uBlend.w & 0x1F).rgb);
    }
    ivec3 under = has3D ? c3.rgb : uBackdrop;
    ivec3 c = under;
    if (plan.a == 2)
    {
        bool target2 = (blendCnt & (has3D ? 0x100 : 0x2000)) != 0;
        c = target2 ? min((plan.rgb * uBlend.y + under * uBlend.z + 8) >> 4, ivec3(0x3F)) : plan.rgb;
    }
    else if (has3D && (blendCnt & 0x2000) != 0)
    {
        int eva = (c3.a & 0x1F) + 1;
        if (eva < 32) c = min((c3.rgb * eva + uBackdrop * (32 - eva) + 0x10) >> 5, ivec3(0x3F));
    }
    if (plan.a != 2 && (uFx.y & (has3D ? 1 : 0x20)) != 0)
    {
        int evy = min(uFx.x & 0x1F, 16);
        if ((uFx.x >> 14) == 1) c += ((0x3F - c) * evy + 8) >> 4;
        else if ((uFx.x >> 14) == 2) c -= (c * evy + 7) >> 4;
    }
    c = Brightness(ivec4(c, 0), uBlend.w >> 14, uBlend.w & 0x1F).rgb;
    return Out(c);
}

void main()
{
    ivec2 ip = ivec2(floor(vDs));
    if (uBoth != 0)
    {
        int screen = ip.y >= 192 ? 1 : 0;
        ivec2 sp = ivec2(ip.x, ip.y - 192 * screen);
        oColor = Out(Screen(sp, vec2(vDs.x, vDs.y - 192.0 * float(screen)), 192 * screen).rgb);
        return;
    }
    if (ip.x >= 0 && ip.x < 256 && ip.y >= 0 && ip.y < 192)
        oColor = Out(Screen(ip, vDs, 0).rgb);
    else
        oColor = Margin(ip, vDs);
}
)";

struct Gl {
    int supported = -1;
    int scale = 1;
    int maxTexture = 4096;

    GLRenderer* renderer = nullptr;   // owned by the NDS's GPU3D
    int shownColor = 0;
    GLRenderer::View shownView {};

    GLuint prog = 0, vao = 0, vbo = 0;
    GLuint screenTex = 0, planTex = 0;
    int planW = 0, planH = 0;
    GLuint copyFbo = 0, copyTex = 0;
    GLuint capFbo = 0, capTex = 0;
    int capW = 0, capH = 0;
    GLuint winFbo = 0, winTex = 0;
    int winW = 0, winH = 0;
    GLuint packBuf[2] = {0, 0}; // the frame's two pictures on their way back: the 1x copy, the window
    NDS* ds = nullptr;
    GLint uWin = -1, uFlip = -1, u3DView = -1, u3DScale = -1, uPlanRect = -1, uBoth = -1, uBackdrop = -1, uBlend = -1,
          uFx = -1;
};

Gl gl;

// The context, one per process: open makes it and leaves it current, use makes it current (remembering what was),
// release puts that back, close drops it.
namespace ctx {

void fail(const char* what) { fprintf(stderr, "DS RESOLUTION: %s\n", what); }

#ifdef _WIN32

HWND hwnd = nullptr;
HDC dc = nullptr;
HGLRC rc = nullptr;
HDC beforeDc = nullptr;
HGLRC before = nullptr;
bool ours = false;

bool is_open() { return rc != nullptr; }

void remember()
{
    if (ours) return;
    beforeDc = wglGetCurrentDC();
    before = wglGetCurrentContext();
    ours = true;
}

bool use()
{
    if (!dc || !rc) return false;
    if (ours && wglGetCurrentContext() == rc) return true;
    remember();
    return wglMakeCurrent(dc, rc) != 0;
}

void release()
{
    if (!ours) return;
    ours = false;
    wglMakeCurrent(before ? beforeDc : nullptr, before);
}

void close()
{
    release();
    if (rc) wglDeleteContext(rc);
    rc = nullptr;
    if (dc && hwnd) ReleaseDC(hwnd, dc);
    dc = nullptr;
    if (hwnd) DestroyWindow(hwnd);
    hwnd = nullptr;
}

// wglGetProcAddress knows only what came after OpenGL 1.1 (and answers 1, 2, 3 or -1 for some it doesn't); the rest are
// opengl32.dll's own.
void* proc(const char* name)
{
    void* p = (void*) wglGetProcAddress(name);
    const intptr_t v = (intptr_t) p;
    if (v > 3 || v < -1) return p;
    static HMODULE dll = LoadLibraryA("opengl32.dll");
    return dll ? (void*) GetProcAddress(dll, name) : nullptr;
}

// A hidden window and a WGL context (3.3, compatibility: melonDS's shaders are GLSL 1.40).
bool open()
{
    HINSTANCE inst = GetModuleHandleA(nullptr);
    static bool classReady = false;
    if (!classReady) {
        WNDCLASSA wc {};
        // Windows' own function, never one of ours: the class outlives this core, which the host unloads after each game.
        // The next game's core may load at another address, and the window then called into the one that was gone
        // (PD-UFYZFN, PD-8HWAXU: the second DS game closed the app).
        wc.lpfnWndProc = DefWindowProcA;
        wc.hInstance = inst;
        wc.lpszClassName = "PokeDaisyDSCoreGL";
        if (!RegisterClassA(&wc) && GetLastError() != ERROR_CLASS_ALREADY_EXISTS) {
            fail("no window class");
            return false;
        }
        classReady = true;
    }
    hwnd = CreateWindowExA(0, "PokeDaisyDSCoreGL", "PokeDaisy DS GL", WS_OVERLAPPEDWINDOW, 0, 0, 32, 32, nullptr,
                           nullptr, inst, nullptr);
    if (!hwnd) {
        fail("no GL window");
        return false;
    }
    dc = GetDC(hwnd);
    PIXELFORMATDESCRIPTOR pfd {};
    pfd.nSize = sizeof pfd;
    pfd.nVersion = 1;
    pfd.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
    pfd.iPixelType = PFD_TYPE_RGBA;
    pfd.cColorBits = 32;
    pfd.cDepthBits = 24;
    pfd.cStencilBits = 8;
    const int format = ChoosePixelFormat(dc, &pfd);
    if (!format || !SetPixelFormat(dc, format, &pfd)) {
        fail("no pixel format");
        return false;
    }
    HGLRC legacy = wglCreateContext(dc);
    if (!legacy) {
        fail("no GL context");
        return false;
    }
    remember();
    wglMakeCurrent(dc, legacy);
    auto create = (PfnWglCreateContextAttribs) wglGetProcAddress("wglCreateContextAttribsARB");
    HGLRC modern = nullptr;
    if (create) {
        const int attribs[] = {WGL_CONTEXT_MAJOR_VERSION_ARB, 3, WGL_CONTEXT_MINOR_VERSION_ARB, 3,
                               WGL_CONTEXT_PROFILE_MASK_ARB, WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB, 0};
        modern = create(dc, nullptr, attribs);
    }
    if (modern) {
        wglMakeCurrent(dc, modern);
        wglDeleteContext(legacy);
        rc = modern;
    } else {
        rc = legacy;
    }
    return true;
}

#elif defined(__SWITCH__)

// The Switch: an offscreen EGL context on Mesa's driver for the console's GPU (nouveau), the same EGL display SDL's
// renderer draws through on this thread. So the context SDL had current goes back after every entry point (release),
// and the display is never terminated (SDL's would go with it). Everything here draws into framebuffers of our own: no
// window surface, surfaceless where the driver allows it, else a 1 x 1 pbuffer.
EGLDisplay dpy = EGL_NO_DISPLAY;
EGLContext rc = EGL_NO_CONTEXT;
EGLSurface surface = EGL_NO_SURFACE;
EGLDisplay beforeDpy = EGL_NO_DISPLAY;
EGLContext before = EGL_NO_CONTEXT;
EGLSurface beforeDraw = EGL_NO_SURFACE, beforeRead = EGL_NO_SURFACE;
EGLenum beforeApi = EGL_OPENGL_ES_API;
bool ours = false;

bool is_open() { return rc != EGL_NO_CONTEXT; }

bool use()
{
    if (rc == EGL_NO_CONTEXT) return false;
    if (eglGetCurrentContext() == rc) return true;
    if (!ours) {
        beforeDpy = eglGetCurrentDisplay();
        before = eglGetCurrentContext();
        beforeDraw = eglGetCurrentSurface(EGL_DRAW);
        beforeRead = eglGetCurrentSurface(EGL_READ);
        beforeApi = eglQueryAPI();
    }
    ours = true;
    eglBindAPI(EGL_OPENGL_API);
    return eglMakeCurrent(dpy, surface, surface, rc) == EGL_TRUE;
}

void release()
{
    if (!ours) return;
    ours = false;
    eglBindAPI(beforeApi);
    if (before != EGL_NO_CONTEXT)
        eglMakeCurrent(beforeDpy, beforeDraw, beforeRead, before);
    else
        eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    before = EGL_NO_CONTEXT;
}

void close()
{
    release();
    if (dpy != EGL_NO_DISPLAY) {
        if (rc != EGL_NO_CONTEXT) eglDestroyContext(dpy, rc);
        if (surface != EGL_NO_SURFACE) eglDestroySurface(dpy, surface);
    }
    rc = EGL_NO_CONTEXT;
    surface = EGL_NO_SURFACE;
}

void* proc(const char* name) { return (void*) eglGetProcAddress(name); }

bool open()
{
    dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (dpy == EGL_NO_DISPLAY || !eglInitialize(dpy, nullptr, nullptr)) {
        fail("no EGL display");
        return false;
    }
    const EGLenum api = eglQueryAPI();
    if (!eglBindAPI(EGL_OPENGL_API)) {
        fail("no desktop OpenGL in EGL");
        return false;
    }
    const char* exts = eglQueryString(dpy, EGL_EXTENSIONS);
    const bool surfaceless = exts && strstr(exts, "EGL_KHR_surfaceless_context");
    const EGLint want[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_BIT, EGL_SURFACE_TYPE, surfaceless ? 0 : EGL_PBUFFER_BIT,
                           EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE};
    EGLConfig config = nullptr;
    EGLint n = 0;
    if (!eglChooseConfig(dpy, want, &config, 1, &n) || n < 1) {
        eglBindAPI(api);
        fail("no EGL config for OpenGL");
        return false;
    }
    if (!surfaceless) {
        const EGLint size[] = {EGL_WIDTH, 1, EGL_HEIGHT, 1, EGL_NONE};
        surface = eglCreatePbufferSurface(dpy, config, size);
        if (surface == EGL_NO_SURFACE) {
            eglBindAPI(api);
            fail("no EGL pbuffer");
            return false;
        }
    }
    // OpenGL 3.3 core (the WGL / CGL contexts' level), else whatever the driver gives.
    const EGLint core[] = {EGL_CONTEXT_MAJOR_VERSION_KHR, 3, EGL_CONTEXT_MINOR_VERSION_KHR, 3,
                           EGL_CONTEXT_OPENGL_PROFILE_MASK_KHR, EGL_CONTEXT_OPENGL_CORE_PROFILE_BIT_KHR, EGL_NONE};
    rc = eglCreateContext(dpy, config, EGL_NO_CONTEXT, core);
    if (rc == EGL_NO_CONTEXT) rc = eglCreateContext(dpy, config, EGL_NO_CONTEXT, nullptr);
    eglBindAPI(api);
    if (rc == EGL_NO_CONTEXT) {
        fail("no OpenGL context");
        return false;
    }
    fprintf(stderr, "DS RESOLUTION: EGL context (%s)\n", surfaceless ? "surfaceless" : "pbuffer");
    return use();
}

#else

CGLContextObj rc = nullptr;
CGLContextObj before = nullptr;
bool ours = false;
void* library = nullptr;

bool is_open() { return rc != nullptr; }

bool use()
{
    if (!rc) return false;
    if (CGLGetCurrentContext() == rc) return true;
    if (!ours) before = CGLGetCurrentContext();
    ours = true;
    return CGLSetCurrentContext(rc) == kCGLNoError;
}

void release()
{
    if (!ours) return;
    ours = false;
    CGLSetCurrentContext(before);
    before = nullptr;
}

void close()
{
    release();
    if (rc) CGLReleaseContext(rc);
    rc = nullptr;
}

void* proc(const char* name)
{
    if (!library) library = dlopen("/System/Library/Frameworks/OpenGL.framework/OpenGL", RTLD_LAZY | RTLD_LOCAL);
    return library ? dlsym(library, name) : nullptr;
}

// An offscreen CGL context with no window: the 4.1 core profile every Mac since 10.9 has (Apple silicon too), the GPU's
// first. Everything here is drawn into framebuffers of our own, so it needs no drawable.
bool open()
{
    const CGLPixelFormatAttribute gpu[] = {kCGLPFAOpenGLProfile, (CGLPixelFormatAttribute) kCGLOGLPVersion_GL4_Core,
                                           kCGLPFAAccelerated, kCGLPFAAllowOfflineRenderers, (CGLPixelFormatAttribute) 0};
    const CGLPixelFormatAttribute any[] = {kCGLPFAOpenGLProfile, (CGLPixelFormatAttribute) kCGLOGLPVersion_GL4_Core,
                                           (CGLPixelFormatAttribute) 0};
    CGLPixelFormatObj format = nullptr;
    GLint n = 0;
    if ((CGLChoosePixelFormat(gpu, &format, &n) != kCGLNoError || !format) &&
        (CGLChoosePixelFormat(any, &format, &n) != kCGLNoError || !format)) {
        fail("no OpenGL 4.1 pixel format");
        return false;
    }
    const CGLError err = CGLCreateContext(format, nullptr, &rc);
    CGLReleasePixelFormat(format);
    if (err != kCGLNoError || !rc) {
        rc = nullptr;
        fail("no OpenGL context");
        return false;
    }
    return use();
}

#endif

} // namespace ctx

bool make_current() { return ctx::use(); }

#ifdef __SWITCH__
// The Switch's GPU path was put in without a console to try it on: a start that takes the program down must not do it
// at every start after. A marker while it starts (ds-gpu-starting), taken away after its first frames or when the game
// ends; found at the next start, the GPU path is off for this build (ds-gpu-off holds the build's stamp, so a new one
// tries again) and the software renderer draws.
constexpr const char* GPU_STARTING = "sdmc:/switch/pokedaisy/ds-gpu-starting";
constexpr const char* GPU_OFF = "sdmc:/switch/pokedaisy/ds-gpu-off";
constexpr const char* GPU_STAMP = __DATE__ " " __TIME__;
int gpuSettle = 0; // frames left before the marker goes

bool gpu_turned_off()
{
    char text[64] = {};
    if (FILE* f = fopen(GPU_OFF, "rb")) {
        const size_t n = fread(text, 1, sizeof text - 1, f);
        fclose(f);
        text[n] = 0;
        if (!strcmp(text, GPU_STAMP)) return true;
    }
    if (FILE* f = fopen(GPU_STARTING, "rb")) {
        fclose(f);
        remove(GPU_STARTING);
        if (FILE* off = fopen(GPU_OFF, "wb")) {
            fputs(GPU_STAMP, off);
            fclose(off);
        }
        fprintf(stderr, "DS RESOLUTION: the last start on the GPU didn't get going: the software renderer from now on\n");
        return true;
    }
    return false;
}

void gpu_settled()
{
    if (gpuSettle > 0 && --gpuSettle == 0) remove(GPU_STARTING);
}

void gpu_start_done()
{
    if (gpuSettle > 0) {
        gpuSettle = 0;
        remove(GPU_STARTING);
    }
}
#endif

// The context and glad's functions, once per game (pk_nds_gl_end closes it).
bool ensure_gl()
{
    if (ctx::is_open()) return make_current();
    if (gl.supported == 0) return false;
    gl.supported = 0;
#ifdef __SWITCH__
    if (gpu_turned_off()) return false;
    if (FILE* f = fopen(GPU_STARTING, "wb")) {
        fputs(GPU_STAMP, f);
        fclose(f);
        gpuSettle = 300; // about 5 s of frames drawn on the GPU
    }
#endif
    if (!ctx::open()) {
        ctx::close();
        return false;
    }
    if (!gladLoadGLLoader((GLADloadproc) ctx::proc)) {
        ctx::fail("glad didn't load");
        ctx::close();
        return false;
    }
    const char* version = (const char*) glGetString(GL_VERSION);
    GLint major = 0, minor = 0;
    glGetIntegerv(GL_MAJOR_VERSION, &major);
    glGetIntegerv(GL_MINOR_VERSION, &minor);
    if (major < 3 || (major == 3 && minor < 3)) {
        fprintf(stderr, "DS RESOLUTION: OpenGL %d.%d is older than 3.3\n", major, minor);
        ctx::close();
        return false;
    }
    glGetIntegerv(GL_MAX_TEXTURE_SIZE, &gl.maxTexture);
    fprintf(stderr, "DS RESOLUTION: OpenGL %s, %s (textures up to %d)\n", version ? version : "?",
            (const char*) glGetString(GL_RENDERER), gl.maxTexture);
    gl.supported = 1;
    return true;
}

GLuint compile(GLenum type, const char* src)
{
    GLuint s = glCreateShader(type);
    glShaderSource(s, 1, &src, nullptr);
    glCompileShader(s);
    GLint ok = 0;
    glGetShaderiv(s, GL_COMPILE_STATUS, &ok);
    if (!ok) {
        char log[2048];
        glGetShaderInfoLog(s, sizeof log, nullptr, log);
        fprintf(stderr, "DS RESOLUTION compositor: %s\n", log);
        glDeleteShader(s);
        return 0;
    }
    return s;
}

bool ensure_compositor()
{
    if (gl.prog) return true;
    GLuint vs = compile(GL_VERTEX_SHADER, kVS), fs = compile(GL_FRAGMENT_SHADER, kFS);
    if (!vs || !fs) return false;
    gl.prog = glCreateProgram();
    glAttachShader(gl.prog, vs);
    glAttachShader(gl.prog, fs);
    glBindAttribLocation(gl.prog, 0, "aPos");
    glLinkProgram(gl.prog);
    glDeleteShader(vs);
    glDeleteShader(fs);
    GLint ok = 0;
    glGetProgramiv(gl.prog, GL_LINK_STATUS, &ok);
    if (!ok) {
        char log[2048];
        glGetProgramInfoLog(gl.prog, sizeof log, nullptr, log);
        fprintf(stderr, "DS RESOLUTION compositor: %s\n", log);
        glDeleteProgram(gl.prog);
        gl.prog = 0;
        return false;
    }
    glUseProgram(gl.prog);
    glUniform1i(glGetUniformLocation(gl.prog, "uScreen"), 0);
    glUniform1i(glGetUniformLocation(gl.prog, "u3D"), 1);
    glUniform1i(glGetUniformLocation(gl.prog, "uPlan"), 2);
    gl.uWin = glGetUniformLocation(gl.prog, "uWin");
    gl.uFlip = glGetUniformLocation(gl.prog, "uFlip");
    gl.u3DView = glGetUniformLocation(gl.prog, "u3DView");
    gl.u3DScale = glGetUniformLocation(gl.prog, "u3DScale");
    gl.uPlanRect = glGetUniformLocation(gl.prog, "uPlanRect");
    gl.uBoth = glGetUniformLocation(gl.prog, "uBoth");
    gl.uBackdrop = glGetUniformLocation(gl.prog, "uBackdrop");
    gl.uBlend = glGetUniformLocation(gl.prog, "uBlend");
    gl.uFx = glGetUniformLocation(gl.prog, "uFx");

    const float quad[] = {-1, -1, 1, -1, -1, 1, 1, 1};
    glGenVertexArrays(1, &gl.vao);
    glBindVertexArray(gl.vao);
    glGenBuffers(1, &gl.vbo);
    glBindBuffer(GL_ARRAY_BUFFER, gl.vbo);
    glBufferData(GL_ARRAY_BUFFER, sizeof quad, quad, GL_STATIC_DRAW);
    glEnableVertexAttribArray(0);
    glVertexAttribPointer(0, 2, GL_FLOAT, GL_FALSE, 0, nullptr);
    glBindVertexArray(0);

    auto texture = [](GLuint& t) {
        glGenTextures(1, &t);
        glBindTexture(GL_TEXTURE_2D, t);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    };
    texture(gl.screenTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8UI, 256 * 3 + 1, 192 * 2, 0, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE, nullptr);
    texture(gl.planTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    gl.planW = gl.planH = 1;
    texture(gl.copyTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, W, H * 2, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glGenFramebuffers(1, &gl.copyFbo);
    glBindFramebuffer(GL_FRAMEBUFFER, gl.copyFbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, gl.copyTex, 0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    return true;
}

// The window's picture, drawn ahead. pk_nds_gl_frame draws the 1x copy and, when the last frame's window was asked for,
// the same window again, and only then waits for the GPU: one wait a frame, where a picture drawn and read at a time
// made two. A window asked for at another place is drawn when it's asked for, as before.
struct Ahead {
    int x = 0, y = 0, w = 0, h = 0, outW = 0, outH = 0;
    bool asked = false; // since the last frame
    bool ready = false; // this frame's is in packBuf[1]
};
Ahead ahead;

// Where a frame's time goes with the 3D on the GPU: a line every 5 s beside the host's own, on the Switch (its log is what
// testers send) and with POCKET_PERF.
struct Timing {
    using Clock = std::chrono::steady_clock;
    Clock::time_point begin {}, window {};
    double engine = 0, draw = 0, wait = 0, show = 0;
    int frames = 0, late = 0;
    static double ms(Clock::time_point a, Clock::time_point b) { return std::chrono::duration<double, std::milli>(b - a).count(); }
    void line(Clock::time_point now)
    {
#ifndef __SWITCH__
        static const bool on = std::getenv("POCKET_PERF") != nullptr;
        if (!on) return;
#endif
        if (window == Clock::time_point {}) window = now;
        if (ms(window, now) < 5000 || !frames) return;
        fprintf(stderr, "perf: DS RESOLUTION %dx: the DS %.2f ms, drawing %.2f, waiting for the GPU %.2f, the window %.2f (%d of %d drawn late)\n",
                gl.scale, engine / frames, draw / frames, wait / frames, show / frames, late, frames);
        engine = draw = wait = show = 0;
        frames = late = 0;
        window = now;
    }
};
Timing timing;

// The bound framebuffer's w x h pixels into packBuf[i], without waiting for them.
void pack(int i, int w, int h, GLenum format)
{
    if (!gl.packBuf[0]) glGenBuffers(2, gl.packBuf);
    glBindBuffer(GL_PIXEL_PACK_BUFFER, gl.packBuf[i]);
    glBufferData(GL_PIXEL_PACK_BUFFER, (GLsizeiptr) w * h * 4, nullptr, GL_STREAM_READ);
    glReadPixels(0, 0, w, h, format, GL_UNSIGNED_BYTE, nullptr);
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
}

// packBuf[i]'s first [pixels] and the ones after them (waits until the GPU has written them).
bool unpack(int i, size_t pixels, uint32_t* out, uint32_t* after)
{
    glBindBuffer(GL_PIXEL_PACK_BUFFER, gl.packBuf[i]);
    const size_t all = pixels * (after ? 2 : 1);
    const auto* px = (const uint32_t*) glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, (GLsizeiptr) (all * 4), GL_MAP_READ_BIT);
    if (px) {
        memcpy(out, px, pixels * 4);
        if (after) memcpy(after, px + pixels, pixels * 4);
        glUnmapBuffer(GL_PIXEL_PACK_BUFFER);
    }
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
    return px != nullptr;
}

void drop_compositor()
{
    if (gl.prog) glDeleteProgram(gl.prog);
    if (gl.vao) glDeleteVertexArrays(1, &gl.vao);
    if (gl.vbo) glDeleteBuffers(1, &gl.vbo);
    GLuint tex[] = {gl.screenTex, gl.planTex, gl.copyTex, gl.capTex, gl.winTex};
    glDeleteTextures(5, tex);
    if (gl.copyFbo) glDeleteFramebuffers(1, &gl.copyFbo);
    if (gl.capFbo) glDeleteFramebuffers(1, &gl.capFbo);
    if (gl.winFbo) glDeleteFramebuffers(1, &gl.winFbo);
    if (gl.packBuf[0]) glDeleteBuffers(2, gl.packBuf);
    gl.packBuf[0] = gl.packBuf[1] = 0;
    ahead = Ahead {};
    gl.prog = gl.vao = gl.vbo = gl.screenTex = gl.planTex = gl.copyTex = gl.copyFbo = 0;
    gl.capFbo = gl.capTex = gl.winFbo = gl.winTex = 0;
    gl.capW = gl.capH = gl.winW = gl.winH = 0;
}

void on_blit(const GPU&, GLRenderer& renderer, void*)
{
    // At this frame's VBlank: its 3D is the colour texture drawn last.
    gl.shownColor = renderer.GetCurrentColor();
    gl.shownView = renderer.GetView(gl.shownColor);
}

void compose(float x, float y, float w, float h, bool flip, bool both)
{
    glUniform4f(gl.uWin, x, y, w, h);
    glUniform1i(gl.uFlip, flip ? 1 : 0);
    glUniform1i(gl.uBoth, both ? 1 : 0);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
}

// The compositor's state for this frame's window: the 2D lines, the 3D, EXPAND's plan.
bool bind_frame(NDS* nds, float x, float y, float w, float h)
{
    if (!gl.renderer || !gl.prog || !nds) return false;
    GPU& gpu = nds->GPU;
    const int fb = gpu.FrontBuffer;
    if (!gpu.Framebuffer[fb][0] || !gpu.Framebuffer[fb][1]) return false;
    glDisable(GL_DEPTH_TEST);
    glDisable(GL_STENCIL_TEST);
    glDisable(GL_BLEND);
    glDisable(GL_SCISSOR_TEST);
    glColorMask(GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glUseProgram(gl.prog);
    glBindVertexArray(gl.vao);
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, gl.screenTex);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 256 * 3 + 1, 192, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE,
                    gpu.Framebuffer[fb][0].get());
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 192, 256 * 3 + 1, 192, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE,
                    gpu.Framebuffer[fb][1].get());
    const GLRenderer::View& v = gl.shownView;
    glActiveTexture(GL_TEXTURE1);
    glBindTexture(GL_TEXTURE_2D, gl.renderer->GetColorTexture(gl.shownColor));
    glUniform4i(gl.u3DView, v.OffX, v.OffY, v.ViewW, v.ViewH);
    glUniform1i(gl.u3DScale, v.Scale);
    PkNdsWidePlan plan;
    pk_nds_wide_plan(&plan);
    glActiveTexture(GL_TEXTURE2);
    glBindTexture(GL_TEXTURE_2D, gl.planTex);
    const int px0 = std::max(plan.x0, (int) x), py0 = std::max(plan.y0, (int) y);
    const int px1 = std::min(plan.x1, (int) (x + w)), py1 = std::min(plan.y1, (int) (y + h));
    if (plan.valid && px1 > px0 && py1 > py0) {
        const int pw = px1 - px0, ph = py1 - py0;
        if (pw > gl.planW || ph > gl.planH) {
            gl.planW = std::max(pw, gl.planW);
            gl.planH = std::max(ph, gl.planH);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, gl.planW, gl.planH, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        }
        glPixelStorei(GL_UNPACK_ROW_LENGTH, plan.stride);
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, pw, ph, GL_RGBA, GL_UNSIGNED_BYTE,
                        plan.px + (ptrdiff_t) py0 * plan.stride + px0);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0);
        glUniform4i(gl.uPlanRect, px0, py0, pw, ph);
        glUniform3i(gl.uBackdrop, (GLint) (plan.backdrop & 0x3F), (GLint) ((plan.backdrop >> 8) & 0x3F),
                    (GLint) ((plan.backdrop >> 16) & 0x3F));
        glUniform4i(gl.uBlend, (GLint) plan.blendCnt, (GLint) plan.eva, (GLint) plan.evb, (GLint) plan.brightness);
        glUniform2i(gl.uFx, (GLint) plan.fx, (GLint) plan.fxTargets);
    } else {
        glUniform4i(gl.uPlanRect, 0, 0, 0, 0);
    }
    return true;
}

// A target framebuffer of [w] x [h] texels (the wide window's or the two screens' copy), grown as needed.
bool target(GLuint& fbo, GLuint& tex, int& haveW, int& haveH, int w, int h)
{
    if (w <= 0 || h <= 0) return false;
    if (!fbo) {
        glGenFramebuffers(1, &fbo);
        glGenTextures(1, &tex);
    }
    if (haveW != w || haveH != h) {
        glBindTexture(GL_TEXTURE_2D, tex);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, tex, 0);
        haveW = w;
        haveH = h;
    }
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glViewport(0, 0, w, h);
    return true;
}

} // namespace

int pk_nds_gl_set_scale(NDS* nds, int scale)
{
    scale = std::clamp(scale, 1, 8);
    if (!nds) return 1;
    if (scale < 2) {
        if (gl.renderer) {
            make_current();
            nds->GPU.SetRenderer3D(std::make_unique<SoftRenderer>());
            static_cast<SoftRenderer&>(nds->GPU.GetRenderer3D()).SetThreaded(true, nds->GPU);
            gl.renderer = nullptr;
            pk_nds_wide_gpu(false, 1, gl.maxTexture);
            fprintf(stderr, "DS RESOLUTION: the 3D is back on the CPU\n");
        }
        gl.scale = 1;
        return 1;
    }
    if (!ensure_gl() || !ensure_compositor()) {
#ifdef __SWITCH__
        gpu_start_done(); // a start that failed cleanly took nothing down
#endif
        return pk_nds_gl_set_scale(nds, 1);
    }
    if (!gl.renderer) {
        std::unique_ptr<GLRenderer> r = GLRenderer::New();
        if (!r) {
            fprintf(stderr, "DS RESOLUTION: melonDS's OpenGL renderer didn't start\n");
            gl.supported = 0;
#ifdef __SWITCH__
            gpu_start_done();
#endif
            return pk_nds_gl_set_scale(nds, 1);
        }
        r->SetRenderSettings(false, scale);
        r->BlitHook = on_blit;
        r->Wide = pk_nds_wide_gpu_list();
        gl.renderer = r.get();
        nds->GPU.SetRenderer3D(std::move(r));
        fprintf(stderr, "DS RESOLUTION: the 3D is on the GPU at %dx\n", scale);
    } else {
        gl.renderer->SetRenderSettings(false, scale);
    }
    gl.scale = scale;
    gl.shownColor = 0;
    gl.shownView = GLRenderer::View();
    pk_nds_wide_gpu(true, scale, gl.maxTexture);
    return scale;
}

int pk_nds_gl_scale() { return gl.renderer ? gl.scale : 1; }

int pk_nds_gl_supported()
{
#ifdef __SWITCH__
    // Not tried until a player picks a DS RESOLUTION past ORIGINAL (pk_nds_gl_set_scale): a DS game at ORIGINAL never
    // opens a context. Until then the row is offered, unless an earlier start turned the GPU path off.
    if (gl.supported < 0) return gpu_turned_off() ? (gl.supported = 0) : 1;
#endif
    if (gl.supported < 0) ensure_gl();
    return gl.supported == 1 ? 1 : 0;
}

void pk_nds_gl_end(NDS* nds)
{
#ifdef __SWITCH__
    gpu_start_done();
#endif
    if (!ctx::is_open()) return;
    make_current();
    if (nds && gl.renderer) pk_nds_gl_set_scale(nds, 1);
    drop_compositor();
    ctx::close();
    gl.scale = 1;
    gl.supported = -1;
}

void pk_nds_gl_release() { ctx::release(); }

void pk_nds_gl_begin_frame()
{
    ahead.ready = false;
    timing.begin = Timing::Clock::now();
    if (gl.renderer) make_current();
}

void pk_nds_gl_set_window(ANativeWindow*) {}

void pk_nds_gl_capture(bool) {}
const uint32_t* pk_nds_gl_captured(int* w, int* h)
{
    if (w) *w = 0;
    if (h) *h = 0;
    return nullptr;
}
bool pk_nds_gl_frame_info(int64_t, int32_t*) { return false; }
extern "C" {
// BananaDS's own hooks (pk_nds_cores.h declares them with C linkage): that third DS core isn't built for the desktop.
void pk_ndsb_set_window(struct ANativeWindow*) {}
void pk_ndsb_set_wild_rates(const int32_t*, int) {}
void pk_ndsb_main_first(bool) {}
void pk_ndsb_set_hm_owned(uint32_t) {}
}

#ifdef __APPLE__
// The iPhone app's way out of the GPU (an IOSurface, its Metal fence): the Mac core reads its frames back instead.
void* pk_nds_gl_iosurface_acquire(int32_t*, int64_t*, void** outSharedEvent, uint64_t* outSignalValue)
{
    if (outSharedEvent) *outSharedEvent = nullptr;
    if (outSignalValue) *outSignalValue = 0;
    return nullptr;
}
void pk_nds_gl_iosurface_release(int64_t) {}
void pk_nds_gl_disable(NDS* nds)
{
    gl.supported = 0;
    pk_nds_gl_set_scale(nds, 1);
}
#endif

// (The last word, a game played on the lower screen: Android's and iOS's alone, pk_nds_main_first.)
bool pk_nds_gl_frame(NDS* nds, int x, int y, int w, int h, uint32_t* top, uint32_t* bottom, int)
{
    if (!gl.renderer || !gl.prog || !nds) return false;
#ifdef __SWITCH__
    gpu_settled();
#endif
    gl.ds = nds;
    const auto t0 = Timing::Clock::now();
    auto t1 = t0;
    if (!make_current()) return false;
    if (!bind_frame(nds, (float) x, (float) y, (float) w, (float) h)) return false;
    // Both screens at 1x: the core's own 256 x 192 copies (the HUD, the touch panel, EXPAND's checks).
    int haveW = gl.capW, haveH = gl.capH;
    GLuint fbo = gl.capFbo, tex = gl.capTex;
    if (target(fbo, tex, haveW, haveH, W, H * 2)) {
        gl.capFbo = fbo;
        gl.capTex = tex;
        gl.capW = haveW;
        gl.capH = haveH;
        compose(0, 0, W, H * 2, false, true);
        if (top && bottom) {
            pack(0, W, H * 2, GL_RGBA);
            const Ahead want = ahead;
            ahead.asked = false;
            haveW = gl.winW, haveH = gl.winH;
            fbo = gl.winFbo, tex = gl.winTex;
            if (want.asked && bind_frame(nds, (float) want.x, (float) want.y, (float) want.w, (float) want.h) &&
                target(fbo, tex, haveW, haveH, want.outW, want.outH)) {
                gl.winFbo = fbo;
                gl.winTex = tex;
                gl.winW = haveW;
                gl.winH = haveH;
                compose((float) want.x, (float) want.y, (float) want.w, (float) want.h, false, false);
                pack(1, want.outW, want.outH, GL_BGRA);
                ahead.ready = true;
            }
            t1 = Timing::Clock::now();
            if (!unpack(0, (size_t) W * H, top, bottom)) { // no buffer to map: read it the plain way
                static std::vector<uint32_t> both;
                both.resize((size_t) W * H * 2);
                glBindFramebuffer(GL_FRAMEBUFFER, gl.capFbo);
                glReadPixels(0, 0, W, H * 2, GL_RGBA, GL_UNSIGNED_BYTE, both.data());
                memcpy(top, both.data(), (size_t) W * H * 4);
                memcpy(bottom, both.data() + (size_t) W * H, (size_t) W * H * 4);
            }
        }
    }
    glBindVertexArray(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glActiveTexture(GL_TEXTURE0);
    const auto t2 = Timing::Clock::now();
    timing.engine += Timing::ms(timing.begin, t0);
    timing.draw += Timing::ms(t0, t1);
    timing.wait += Timing::ms(t1, t2);
    timing.frames++;
    timing.line(t2);
    return true;
}

// The Android app's bug report asks what a one-colour picture was made of; the desktop builds never do.
void pk_nds_gl_describe(NDS*, char* out, int cap)
{
    if (cap > 0) out[0] = 0;
}

bool pk_nds_gl_window(int x, int y, int w, int h, int outW, int outH, uint32_t* out)
{
    if (!gl.ds || !gl.renderer || !gl.prog || !out || w <= 0 || h <= 0 || outW <= 0 || outH <= 0) return false;
    const auto t0 = Timing::Clock::now();
    const bool here = ahead.ready && ahead.x == x && ahead.y == y && ahead.w == w && ahead.h == h && ahead.outW == outW &&
                      ahead.outH == outH;
    ahead = Ahead {x, y, w, h, outW, outH, true, here};
    if (!make_current()) return false;
    if (here && unpack(1, (size_t) outW * outH, out, nullptr)) {
        timing.show += Timing::ms(t0, Timing::Clock::now());
        return true;
    }
    ahead.ready = false;
    timing.late++;
    if (!bind_frame(gl.ds, (float) x, (float) y, (float) w, (float) h)) return false;
    int haveW = gl.winW, haveH = gl.winH;
    GLuint fbo = gl.winFbo, tex = gl.winTex;
    if (!target(fbo, tex, haveW, haveH, outW, outH)) return false;
    gl.winFbo = fbo;
    gl.winTex = tex;
    gl.winW = haveW;
    gl.winH = haveH;
    compose((float) x, (float) y, (float) w, (float) h, false, false);
    glReadPixels(0, 0, outW, outH, GL_BGRA, GL_UNSIGNED_BYTE, out); // the shader's alpha is 1 everywhere
    glBindVertexArray(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glActiveTexture(GL_TEXTURE0);
    timing.show += Timing::ms(t0, Timing::Clock::now());
    return true;
}
