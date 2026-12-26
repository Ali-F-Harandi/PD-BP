// See pk_nds_gl.h. The compositor's colour maths are melonDS's own (its GL compositor, GPU_OpenGL_shaders.h, and the
// soft renderer's blends for EXPAND's margins, pk_nds_wide.cpp's composed()), in one shader of ours.

#include "pk_nds_gl.h"
#include "pk_nds_frame.h"
#include "pk_nds_wide.h"

#include <NDS.h>
#include <GPU.h>
#include <GPU3D_OpenGL.h>
#include <GPU3D_Soft.h>

#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl32.h>

#ifdef __APPLE__
#include <TargetConditionals.h>
#if TARGET_OS_IPHONE
#define PK_NDS_GL_IOS 1
#include <CoreFoundation/CoreFoundation.h>
#include <IOSurface/IOSurfaceRef.h>
#include <EGL/eglext_angle.h>
#include <GLES2/gl2ext.h>
#endif
#endif

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <ctime>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#ifdef __ANDROID__
#include <android/log.h>
#include <android/native_window.h>
#define LOG_TAG "pokedaisy/nds-gl"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#else
// nds_dump on the Mac (ANGLE): no window, frames kept in memory (pk_nds_gl_capture).
#define LOGI(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#define LOGE(...) (fprintf(stderr, __VA_ARGS__), fputc('\n', stderr))
#endif

using namespace melonDS;

namespace {

constexpr int W = 256, H = 192;
// The window's texels at most (as pk_nds_wide.cpp's GPU_BUDGET for the 3D): a far zoom-out is put out at a lower scale.
constexpr long long OUT_BUDGET = 256LL * 8 * 192 * 8 * 3 / 2;

const char* kVS = R"(#version 300 es
in vec2 aPos;
uniform vec4 uWin;   // the window in DS pixels: x, y, w, h
uniform int uFlip;   // 1: the window's row 0 at the image's top (the SurfaceTexture), 0: at the target's row 0 (a readback)
out vec2 vDs;
void main()
{
    float fy = uFlip != 0 ? 0.5 - 0.5 * aPos.y : 0.5 + 0.5 * aPos.y;
    vDs = vec2(uWin.x + (0.5 + 0.5 * aPos.x) * uWin.z, uWin.y + fy * uWin.w);
    gl_Position = vec4(aPos, 0.0, 1.0);
}
)";

const char* kFS = R"(#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
precision highp usampler2D;

uniform usampler2D uScreen;   // both screens' 2D lines, melonDS's accelerated layout: 3 x 256 + 1 words a line
uniform sampler2D u3D;        // the frame's 3D (B, G, R, A, as melonDS's renderer writes it)
uniform ivec4 u3DView;        // the screen's (0, 0) at (x, y) in it, w x h DS pixels
uniform int u3DScale;
uniform sampler2D uPlan;      // EXPAND's margins: colour, and what to do there in alpha (PK_NDS_PLAN_*)
uniform ivec4 uPlanRect;      // what it covers: x, y, w, h in DS pixels (w 0: no margins)
uniform int uPlanUniform;     // 1: every margin pixel is PK_NDS_PLAN_3D (skip uPlan texelFetch & upload)
uniform int uBoth;            // 1: both screens, rows 0-383 (the 1x copy); 0: the top screen and its margins
uniform ivec3 uBackdrop;      // the margins' compose: the backdrop (6 bits a channel), BLDCNT, EVA, EVB, brightness
uniform ivec4 uBlend;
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
    // mbright.a == HOFS bit0..7, mbright.b bit7 == HOFS bit8 (sign)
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
            // 3D on top, blending
            if (_3dpix.a > 0)
            {
                int eva = (_3dpix.a & 0x1F) + 1;
                int evb = 32 - eva;
                val1 = min(((_3dpix * eva) + (val1 * evb) + 0x10) >> 5, 0x3F);
            }
            else
                val1 = val2;
        }
        else if (compmode == 1)
        {
            // 3D on bottom, blending
            if (_3dpix.a > 0)
                val1 = min(((val1 * val3.g) + (_3dpix * val3.b) + 0x8) >> 4, 0x3F);
            else
                val1 = val2;
        }
        else if (compmode <= 3)
        {
            // 3D on top, normal / fade
            if (_3dpix.a > 0)
            {
                int evy = val3.g;
                val1 = _3dpix;
                if (compmode == 2) val1 += (((0x3F - val1) * evy) + 0x8) >> 4;
                else if (compmode == 3) val1 -= ((val1 * evy) + 0x7) >> 4;
            }
            else
                val1 = val2;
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

// A margin pixel by EXPAND's plan: pk_nds_wide.cpp's composed() - the 3D under the 2D blended over it, else the 3D's
// alpha against the backdrop - or a battle's 3D over its background, then the master brightness.
vec4 Margin(ivec2 ip, vec2 p)
{
    ivec2 q = ip - uPlanRect.xy;
    if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, uPlanRect.zw))) return vec4(0.0, 0.0, 0.0, 1.0);
    ivec4 plan = uPlanUniform != 0 ? ivec4(0, 0, 0, 1) : ivec4(texelFetch(uPlan, q, 0) * 255.0 + 0.5);
    if (plan.a == 0) return vec4(vec3(plan.rgb) / 255.0, 1.0);
    if (plan.a == 3)
    {
        ivec2 s = ivec2(plan.r | (plan.b << 8), plan.g);
        return Out(Screen(s, vec2(s) + 0.5, 0).rgb);
    }
    // The 3D layer's scroll on this line (BG0HOFS), read as Screen() does: a game that shifts it line by line (HeartGold's
    // walk with a poisoned Pokemon) shifts the margin's 3D with it. The rows above and below mirror the screen's.
    int row = ip.y < 0 ? min(-1 - ip.y, 191) : ip.y > 191 ? max(383 - ip.y, 0) : ip.y;
    ivec4 mbright = ivec4(texelFetch(uScreen, ivec2(768, row), 0));
    ivec4 c3 = Fetch3D(vec2(p.x + float(mbright.a - ((mbright.b & 0x80) * 2)), p.y));
    bool has3D = c3.a > 0;
    int blendCnt = uBlend.x;
    if (plan.a == 4)
    {
        // A battle: its 3D over the background, or a sprite (PK_NDS_PLAN_UNDER_OBJ)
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
        // BLDCNT's brightness up / down (melonDS's biases: 8 up, 7 down; the master brightness's are 0 / 15).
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

struct Info {
    int64_t ts = -1;
    int32_t v[6] = {};
};

struct Gl {
    EGLDisplay dpy = EGL_NO_DISPLAY;
    EGLConfig cfg = nullptr;
    EGLContext ctx = EGL_NO_CONTEXT;
    EGLSurface pbuf = EGL_NO_SURFACE;
    EGLSurface winSurf = EGL_NO_SURFACE;
    ANativeWindow* win = nullptr;
    int winW = 0, winH = 0;   // the buffers' size asked for
    int supported = -1;
    int scale = 1;
    int maxTexture = 4096;
    PFNEGLPRESENTATIONTIMEANDROIDPROC presentationTime = nullptr;

    GLRenderer* renderer = nullptr;   // owned by the NDS's GPU3D
    int shownColor = 0;               // the colour texture the frame now ending shows (recorded at its VBlank)
    GLRenderer::View shownView {};

    GLuint prog = 0, vao = 0, vbo = 0;
    GLuint screenTex[2] = {};
    int screenTexNext = 0;
    GLuint planTex = 0;
    int planW = 0, planH = 0;
    std::vector<uint32_t> planShadow;
    int planShadowX0 = 0, planShadowY0 = 0, planShadowW = 0, planShadowH = 0;
    bool planShadowValid = false;
    GLuint copyFbo = 0, copyTex = 0;
    GLuint pbo[2] = {};
    bool pboFull[2] = {};
    bool pboHasBottom[2] = {};
    int pboNext = 0;
    GLint uWin = -1, uFlip = -1, u3DView = -1, u3DScale = -1, uPlanRect = -1, uPlanUniform = -1, uBoth = -1, uBackdrop = -1, uBlend = -1, uFx = -1;

    std::mutex winLock;
    bool winPending = false;
    ANativeWindow* winNext = nullptr;

    std::mutex infoLock;
    Info info[16];
    int infoNext = 0;

    // pk_nds_gl_capture: each frame's window also composed into capFbo and read back (nds_dump, no window there)
    bool capture = false;
    GLuint capFbo = 0, capTex = 0;
    int capW = 0, capH = 0;
    std::vector<uint32_t> captured;
    int capturedW = 0, capturedH = 0;

#ifdef PK_NDS_GL_IOS
    static constexpr int IOS_SLOTS = 3;
    struct IosSlot {
        IOSurfaceRef surface = nullptr;
        EGLSurface eglSurf = EGL_NO_SURFACE;
        GLuint tex = 0;
        GLuint fbo = 0;
        int w = 0, h = 0;
        int refs = 0;
        uint64_t signalValue = 0;
    };
    bool metalSharedEventSync = false;
    PFNEGLCOPYMETALSHAREDEVENTANGLEPROC copyMetalSharedEvent = nullptr;
    void* iosSharedEvent = nullptr;
    uint64_t iosSharedEventValue = 0;
    std::mutex iosLock;
    IosSlot iosSlots[IOS_SLOTS];
    uint64_t iosGen = 1;
    int iosNext = 0;
    int iosShown = -1;
    int32_t iosShownInfo[6] = {};
#endif
};

Gl gl;

const char* eglErr() {
    static char buf[16];
    snprintf(buf, sizeof(buf), "0x%04X", eglGetError());
    return buf;
}

bool makeCurrent()
{
    EGLSurface s = gl.winSurf != EGL_NO_SURFACE ? gl.winSurf : gl.pbuf;
    if (eglGetCurrentContext() == gl.ctx && eglGetCurrentSurface(EGL_DRAW) == s) return true;
    if (!eglMakeCurrent(gl.dpy, s, s, gl.ctx)) {
        LOGE("eglMakeCurrent: %s", eglErr());
        return false;
    }
    return true;
}

bool hasExtension(const char* name)
{
    GLint n = 0;
    glGetIntegerv(GL_NUM_EXTENSIONS, &n);
    for (GLint i = 0; i < n; i++)
        if (!strcmp((const char*) glGetStringi(GL_EXTENSIONS, (GLuint) i), name)) return true;
    return false;
}

#if defined(PK_NDS_GL_IOS) || defined(__ANDROID__)
bool hasEglExtension(EGLDisplay dpy, const char* name)
{
    const char* exts = eglQueryString(dpy, EGL_EXTENSIONS);
    if (!exts || !name) return false;
    const size_t len = strlen(name);
    const char* p = exts;
    while ((p = strstr(p, name)) != nullptr) {
        const bool startOk = (p == exts) || (p[-1] == ' ');
        const bool endOk = (p[len] == '\0') || (p[len] == ' ');
        if (startOk && endOk) return true;
        p += len;
    }
    return false;
}
#endif

// An OpenGL ES 3 context of our own (a 16 x 16 pbuffer until a window comes): 3.2, or 3.0 / 3.1 with
// OES / EXT_draw_buffers_indexed (melonDS's renderer masks its two colour targets apart) - once per process.
bool ensureEgl()
{
    if (gl.supported == 0) return false;
    if (gl.ctx != EGL_NO_CONTEXT) return makeCurrent();
    gl.supported = 0;
#ifdef PK_NDS_GL_IOS
    const EGLAttrib dpyAttrs[] = {
        EGL_PLATFORM_ANGLE_TYPE_ANGLE, EGL_PLATFORM_ANGLE_TYPE_METAL_ANGLE,
        EGL_NONE,
    };
    gl.dpy = eglGetPlatformDisplay(EGL_PLATFORM_ANGLE_ANGLE, (void*) EGL_DEFAULT_DISPLAY, dpyAttrs);
    if (gl.dpy != EGL_NO_DISPLAY && !eglInitialize(gl.dpy, nullptr, nullptr)) {
        LOGE("ANGLE Metal eglInitialize failed (%s), trying default display", eglErr());
        gl.dpy = EGL_NO_DISPLAY;
    }
    if (gl.dpy == EGL_NO_DISPLAY) {
        gl.dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
        if (gl.dpy == EGL_NO_DISPLAY || !eglInitialize(gl.dpy, nullptr, nullptr)) {
            LOGE("no EGL display (dpy=%p): %s", gl.dpy, eglErr());
            return false;
        }
    }
#else
    gl.dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY);
    if (gl.dpy == EGL_NO_DISPLAY || !eglInitialize(gl.dpy, nullptr, nullptr)) {
        LOGE("no EGL display: %s", eglErr());
        return false;
    }
#endif
    const EGLint attrs[] = {
        EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT_KHR,
#ifdef PK_NDS_GL_IOS
        EGL_SURFACE_TYPE, EGL_PBUFFER_BIT,
#else
        EGL_SURFACE_TYPE, EGL_WINDOW_BIT | EGL_PBUFFER_BIT,
#endif
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8,
        EGL_NONE,
    };
    EGLint n = 0;
    if (!eglChooseConfig(gl.dpy, attrs, &gl.cfg, 1, &n) || n < 1) {
        LOGE("no OpenGL ES 3 config: %s", eglErr());
        return false;
    }
    int minor = 2;
    for (; minor >= 0 && gl.ctx == EGL_NO_CONTEXT; minor--) {
        const EGLint ctxAttrs[] = {EGL_CONTEXT_MAJOR_VERSION_KHR, 3, EGL_CONTEXT_MINOR_VERSION_KHR, minor, EGL_NONE};
#ifdef __ANDROID__
        // Ahead of the app's own drawing on the GPU: each frame's 3D is read back, so the game waited behind the
        // companion's pictures as it opened (13 - 21 ms a time on an Adreno 610) and the sound ran out. A hint: a driver
        // may turn it down, and one that refuses it gets the plain context.
        if (hasEglExtension(gl.dpy, "EGL_IMG_context_priority")) {
            const EGLint first[] = {EGL_CONTEXT_MAJOR_VERSION_KHR, 3, EGL_CONTEXT_MINOR_VERSION_KHR, minor,
                                    EGL_CONTEXT_PRIORITY_LEVEL_IMG, EGL_CONTEXT_PRIORITY_HIGH_IMG, EGL_NONE};
            gl.ctx = eglCreateContext(gl.dpy, gl.cfg, EGL_NO_CONTEXT, first);
            if (gl.ctx != EGL_NO_CONTEXT) {
                EGLint got = 0;
                eglQueryContext(gl.dpy, gl.ctx, EGL_CONTEXT_PRIORITY_LEVEL_IMG, &got);
                LOGI("GPU priority: %s", got == EGL_CONTEXT_PRIORITY_HIGH_IMG ? "high" : "as the app's");
                continue;
            }
        }
#endif
        gl.ctx = eglCreateContext(gl.dpy, gl.cfg, EGL_NO_CONTEXT, ctxAttrs);
    }
    if (gl.ctx == EGL_NO_CONTEXT) {
        LOGI("no OpenGL ES 3 context (%s): the DS's 3D stays on the CPU", eglErr());
        return false;
    }
    const EGLint pbAttrs[] = {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE};
    gl.pbuf = eglCreatePbufferSurface(gl.dpy, gl.cfg, pbAttrs);
    if (gl.pbuf == EGL_NO_SURFACE || !makeCurrent()) {
        LOGE("no pbuffer: %s", eglErr());
        if (gl.pbuf != EGL_NO_SURFACE) eglDestroySurface(gl.dpy, gl.pbuf);
        eglDestroyContext(gl.dpy, gl.ctx);
        gl.ctx = EGL_NO_CONTEXT;
        gl.pbuf = EGL_NO_SURFACE;
        return false;
    }
    // ES 3.2 has glColorMaski; before it, the extension's.
    const char* names[] = {"glColorMaski", "glColorMaskiOES", "glColorMaskiEXT"};
    const char* exts[] = {nullptr, "GL_OES_draw_buffers_indexed", "GL_EXT_draw_buffers_indexed"};
    for (int i = 0; i < 3 && !OpenGL::ColorMaski; i++) {
        if (i == 0 ? minor + 1 < 2 : !hasExtension(exts[i])) continue;
        OpenGL::ColorMaski = (PFNGLCOLORMASKIPROC) eglGetProcAddress(names[i]);
    }
    if (!OpenGL::ColorMaski) {
        LOGI("OpenGL ES %s without draw_buffers_indexed: the DS's 3D stays on the CPU", (const char*) glGetString(GL_VERSION));
        eglMakeCurrent(gl.dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
        eglDestroySurface(gl.dpy, gl.pbuf);
        eglDestroyContext(gl.dpy, gl.ctx);
        gl.ctx = EGL_NO_CONTEXT;
        gl.pbuf = EGL_NO_SURFACE;
        return false;
    }
#ifdef __ANDROID__
    gl.presentationTime = (PFNEGLPRESENTATIONTIMEANDROIDPROC) eglGetProcAddress("eglPresentationTimeANDROID");
#endif
#ifdef PK_NDS_GL_IOS
    gl.copyMetalSharedEvent = (PFNEGLCOPYMETALSHAREDEVENTANGLEPROC) eglGetProcAddress("eglCopyMetalSharedEventANGLE");
    gl.metalSharedEventSync =
        hasEglExtension(gl.dpy, "EGL_ANGLE_metal_shared_event_sync") && gl.copyMetalSharedEvent != nullptr;
    LOGI("ANGLE Metal shared event sync: %s", gl.metalSharedEventSync ? "enabled" : "unavailable (glFinish fallback)");
#endif
    glGetIntegerv(GL_MAX_TEXTURE_SIZE, &gl.maxTexture);
    LOGI("GPU renderer's context: %s, %s (textures up to %d)", (const char*) glGetString(GL_VERSION),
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
        char log[1024];
        glGetShaderInfoLog(s, sizeof(log), nullptr, log);
        LOGE("compositor shader: %s", log);
        glDeleteShader(s);
        return 0;
    }
    return s;
}

bool ensureCompositor()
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
        char log[1024];
        glGetProgramInfoLog(gl.prog, sizeof(log), nullptr, log);
        LOGE("compositor link: %s", log);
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
    gl.uPlanUniform = glGetUniformLocation(gl.prog, "uPlanUniform");
    gl.uBoth = glGetUniformLocation(gl.prog, "uBoth");
    gl.uBackdrop = glGetUniformLocation(gl.prog, "uBackdrop");
    gl.uBlend = glGetUniformLocation(gl.prog, "uBlend");
    gl.uFx = glGetUniformLocation(gl.prog, "uFx");

    const float quad[] = {-1, -1, 1, -1, -1, 1, 1, 1};
    glGenVertexArrays(1, &gl.vao);
    glBindVertexArray(gl.vao);
    glGenBuffers(1, &gl.vbo);
    glBindBuffer(GL_ARRAY_BUFFER, gl.vbo);
    glBufferData(GL_ARRAY_BUFFER, sizeof(quad), quad, GL_STATIC_DRAW);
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
    for (GLuint& t : gl.screenTex) {
        texture(t);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8UI, 256 * 3 + 1, 192 * 2, 0, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE, nullptr);
    }
    gl.screenTexNext = 0;
    texture(gl.planTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    gl.planW = gl.planH = 1;
    texture(gl.copyTex);
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, W, H * 2, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    glGenFramebuffers(1, &gl.copyFbo);
    glBindFramebuffer(GL_FRAMEBUFFER, gl.copyFbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, gl.copyTex, 0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glGenBuffers(2, gl.pbo);
    for (GLuint b : gl.pbo) {
        glBindBuffer(GL_PIXEL_PACK_BUFFER, b);
        glBufferData(GL_PIXEL_PACK_BUFFER, W * H * 2 * 4, nullptr, GL_STREAM_READ);
    }
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
    gl.pboFull[0] = gl.pboFull[1] = false;
    gl.pboHasBottom[0] = gl.pboHasBottom[1] = false;
    return true;
}

void dropCompositor()
{
    if (gl.prog) glDeleteProgram(gl.prog);
    if (gl.vao) glDeleteVertexArrays(1, &gl.vao);
    if (gl.vbo) glDeleteBuffers(1, &gl.vbo);
    GLuint tex[] = {gl.screenTex[0], gl.screenTex[1], gl.planTex, gl.copyTex};
    glDeleteTextures(4, tex);
    if (gl.copyFbo) glDeleteFramebuffers(1, &gl.copyFbo);
    glDeleteBuffers(2, gl.pbo);
    gl.prog = gl.vao = gl.vbo = gl.planTex = gl.copyTex = gl.copyFbo = 0;
    gl.planW = gl.planH = 0;
    gl.planShadow.clear();
    gl.planShadowValid = false;
    gl.screenTex[0] = gl.screenTex[1] = 0;
    gl.screenTexNext = 0;
    gl.pbo[0] = gl.pbo[1] = 0;
    gl.pboFull[0] = gl.pboFull[1] = false;
    gl.pboHasBottom[0] = gl.pboHasBottom[1] = false;
}

#ifdef __ANDROID__
void dropWindowSurface()
{
    if (gl.winSurf == EGL_NO_SURFACE) return;
    eglMakeCurrent(gl.dpy, gl.pbuf, gl.pbuf, gl.ctx);
    eglDestroySurface(gl.dpy, gl.winSurf);
    gl.winSurf = EGL_NO_SURFACE;
}

// A window handed over by pk_nds_gl_set_window: the old one's surface goes, the new one's comes.
void takeWindow()
{
    ANativeWindow* next;
    {
        std::lock_guard<std::mutex> l(gl.winLock);
        if (!gl.winPending) return;
        gl.winPending = false;
        next = gl.winNext;
        gl.winNext = nullptr;
    }
    dropWindowSurface();
    if (gl.win) ANativeWindow_release(gl.win);
    gl.win = next;
    if (!gl.win || gl.ctx == EGL_NO_CONTEXT) return;
    gl.winW = W * gl.scale;
    gl.winH = H * gl.scale;
    ANativeWindow_setBuffersGeometry(gl.win, gl.winW, gl.winH, WINDOW_FORMAT_RGBA_8888);
    gl.winSurf = eglCreateWindowSurface(gl.dpy, gl.cfg, gl.win, nullptr);
    if (gl.winSurf == EGL_NO_SURFACE) {
        LOGE("eglCreateWindowSurface: %s", eglErr());
        return;
    }
    makeCurrent();
    eglSwapInterval(gl.dpy, 0);   // never wait on the window: the SurfaceTexture keeps the newest frame
}
#else
void dropWindowSurface() {}
void takeWindow() {}
#endif

#ifdef PK_NDS_GL_IOS
void dropIosSlot(Gl::IosSlot& s, bool glCurrent)
{
    if (glCurrent) {
        if (s.fbo) glDeleteFramebuffers(1, &s.fbo);
        if (s.eglSurf != EGL_NO_SURFACE && s.tex) {
            glBindTexture(GL_TEXTURE_2D, s.tex);
            eglReleaseTexImage(gl.dpy, s.eglSurf, EGL_BACK_BUFFER);
            glBindTexture(GL_TEXTURE_2D, 0);
        }
        if (s.tex) glDeleteTextures(1, &s.tex);
    }
    if (s.eglSurf != EGL_NO_SURFACE && gl.dpy != EGL_NO_DISPLAY) {
        eglDestroySurface(gl.dpy, s.eglSurf);
    }
    if (s.surface) CFRelease(s.surface);
    s = {};
}

void dropIosSlots(bool glCurrent)
{
    std::lock_guard<std::mutex> l(gl.iosLock);
    for (auto& s : gl.iosSlots) dropIosSlot(s, glCurrent);
    gl.iosGen++;
    gl.iosNext = 0;
    gl.iosShown = -1;
    memset(gl.iosShownInfo, 0, sizeof(gl.iosShownInfo));
}

bool ensureIosSlot(Gl::IosSlot& s, int ow, int oh)
{
    if (s.surface && s.eglSurf != EGL_NO_SURFACE && s.fbo && s.w == ow && s.h == oh) return true;
    dropIosSlot(s, true);
    int bpe = 4;
    int bpr = (ow * bpe + 63) & ~63;
    int allocSize = bpr * oh;
    int fmt = 0x42475241; // 'BGRA' (kCVPixelFormatType_32BGRA)
    CFStringRef keys[] = {
        kIOSurfaceWidth,
        kIOSurfaceHeight,
        kIOSurfaceBytesPerElement,
        kIOSurfaceBytesPerRow,
        kIOSurfaceAllocSize,
        kIOSurfacePixelFormat,
    };
    CFNumberRef vals[] = {
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &ow),
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &oh),
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &bpe),
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &bpr),
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &allocSize),
        CFNumberCreate(kCFAllocatorDefault, kCFNumberIntType, &fmt),
    };
    CFDictionaryRef props = CFDictionaryCreate(
        kCFAllocatorDefault, (const void**) keys, (const void**) vals, 6,
        &kCFTypeDictionaryKeyCallBacks, &kCFTypeDictionaryValueCallBacks);
    for (CFNumberRef v : vals) CFRelease(v);
    s.surface = IOSurfaceCreate(props);
    CFRelease(props);
    if (!s.surface) {
        LOGE("IOSurfaceCreate(%dx%d) failed", ow, oh);
        return false;
    }
    const EGLint pbufAttrs[] = {
        EGL_WIDTH, ow,
        EGL_HEIGHT, oh,
        EGL_IOSURFACE_PLANE_ANGLE, 0,
        EGL_TEXTURE_TARGET, EGL_TEXTURE_2D,
        EGL_TEXTURE_INTERNAL_FORMAT_ANGLE, GL_BGRA_EXT,
        EGL_TEXTURE_FORMAT, EGL_TEXTURE_RGBA,
        EGL_TEXTURE_TYPE_ANGLE, GL_UNSIGNED_BYTE,
        EGL_NONE,
    };
    s.eglSurf = eglCreatePbufferFromClientBuffer(gl.dpy, EGL_IOSURFACE_ANGLE, s.surface, gl.cfg, pbufAttrs);
    if (s.eglSurf == EGL_NO_SURFACE) {
        LOGE("eglCreatePbufferFromClientBuffer(IOSurface %dx%d): %s", ow, oh, eglErr());
        dropIosSlot(s, true);
        return false;
    }
    glActiveTexture(GL_TEXTURE0);
    glGenTextures(1, &s.tex);
    glBindTexture(GL_TEXTURE_2D, s.tex);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
    if (!eglBindTexImage(gl.dpy, s.eglSurf, EGL_BACK_BUFFER)) {
        LOGE("eglBindTexImage(IOSurface %dx%d): %s", ow, oh, eglErr());
        glBindTexture(GL_TEXTURE_2D, 0);
        dropIosSlot(s, true);
        glBindTexture(GL_TEXTURE_2D, gl.screenTex[gl.screenTexNext]);
        glActiveTexture(GL_TEXTURE2);
        return false;
    }
    glGenFramebuffers(1, &s.fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, s.fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, s.tex, 0);
    GLenum status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glBindTexture(GL_TEXTURE_2D, gl.screenTex[gl.screenTexNext]);
    glActiveTexture(GL_TEXTURE2);
    glBindTexture(GL_TEXTURE_2D, gl.planTex);
    if (status != GL_FRAMEBUFFER_COMPLETE) {
        LOGE("IOSurface FBO incomplete: 0x%04X", status);
        dropIosSlot(s, true);
        return false;
    }
    s.w = ow;
    s.h = oh;
    return true;
}
#endif

void onBlit(const GPU&, GLRenderer& renderer, void*)
{
    // At this frame's VBlank: its 3D is the colour texture drawn last (the next frame's is drawn at line 215).
    gl.shownColor = renderer.GetCurrentColor();
    gl.shownView = renderer.GetView(gl.shownColor);
}

int64_t nowNanos()
{
    timespec t {};
    clock_gettime(CLOCK_MONOTONIC, &t);
    return (int64_t) t.tv_sec * 1000000000LL + t.tv_nsec;
}

// Draws the compositor over [x, y, w, h] (DS pixels) into the bound framebuffer's viewport.
void compose(float x, float y, float w, float h, bool flip, bool both)
{
    glUniform4f(gl.uWin, x, y, w, h);
    glUniform1i(gl.uFlip, flip ? 1 : 0);
    glUniform1i(gl.uBoth, both ? 1 : 0);
    glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
}

} // namespace

int pk_nds_gl_set_scale(NDS* nds, int scale)
{
    scale = std::clamp(scale, 1, 8);
    if (!nds) return 1;
    if (scale < 2) {
        if (gl.renderer) {
            makeCurrent();
            nds->GPU.SetRenderer3D(std::make_unique<SoftRenderer>());
            static_cast<SoftRenderer&>(nds->GPU.GetRenderer3D()).SetThreaded(true, nds->GPU);   // as pk_nds_init
            gl.renderer = nullptr;
            pk_nds_wide_gpu(false, 1, gl.maxTexture);
            LOGI("DS 3D back on the CPU");
        }
        gl.scale = 1;
#ifdef PK_NDS_GL_IOS
        gl.iosShown = -1;
#endif
        return 1;
    }
    if (!ensureEgl() || !ensureCompositor()) return pk_nds_gl_set_scale(nds, 1);
    if (!gl.renderer) {
        std::unique_ptr<GLRenderer> r = GLRenderer::New();
        if (!r) {
            LOGE("melonDS's OpenGL renderer didn't start: the DS's 3D stays on the CPU");
            gl.supported = 0;
            return pk_nds_gl_set_scale(nds, 1);
        }
        r->SetRenderSettings(false, scale);
        r->BlitHook = onBlit;
        r->Wide = pk_nds_wide_gpu_list();
        gl.renderer = r.get();
        nds->GPU.SetRenderer3D(std::move(r));
        LOGI("DS 3D on the GPU at %dx", scale);
    } else {
        gl.renderer->SetRenderSettings(false, scale);
    }
    gl.scale = scale;
    gl.shownColor = 0;
    gl.shownView = GLRenderer::View();
    gl.pboFull[0] = gl.pboFull[1] = false;
    pk_nds_wide_gpu(true, scale, gl.maxTexture);
    return scale;
}

int pk_nds_gl_scale() { return gl.renderer ? gl.scale : 1; }

int pk_nds_gl_supported() { return gl.supported; }

void pk_nds_gl_end(NDS* nds)
{
    if (gl.ctx == EGL_NO_CONTEXT) return;
    bool current = makeCurrent();
    if (nds && gl.renderer) pk_nds_gl_set_scale(nds, 1);
    if (current) dropCompositor();
    gl.prog = 0;
#ifdef PK_NDS_GL_IOS
    if (current && gl.iosSharedEvent) glFinish();
    dropIosSlots(current);
    {
        std::lock_guard<std::mutex> l(gl.iosLock);
        if (gl.iosSharedEvent) {
            CFRelease(gl.iosSharedEvent);
            gl.iosSharedEvent = nullptr;
        }
        gl.iosSharedEventValue = 0;
    }
    gl.metalSharedEventSync = false;
    gl.copyMetalSharedEvent = nullptr;
#endif
    dropWindowSurface();
#ifdef __ANDROID__
    if (gl.win) {
        ANativeWindow_release(gl.win);
        gl.win = nullptr;
    }
#endif
    if (current && gl.capFbo) {
        glDeleteFramebuffers(1, &gl.capFbo);
        glDeleteTextures(1, &gl.capTex);
    }
    gl.capFbo = gl.capTex = 0;
    gl.capW = gl.capH = 0;
    eglMakeCurrent(gl.dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
    eglDestroySurface(gl.dpy, gl.pbuf);
    eglDestroyContext(gl.dpy, gl.ctx);
    gl.pbuf = EGL_NO_SURFACE;
    gl.ctx = EGL_NO_CONTEXT;
    gl.scale = 1;
    gl.supported = -1;   // a new game tries again (on this thread: the next emu thread may be another)
    // A window handed over meanwhile stays pending for the next game.
}

void pk_nds_gl_begin_frame()
{
    if (!gl.renderer) return;
    takeWindow();
    makeCurrent();
}

void pk_nds_gl_set_window(ANativeWindow* window)
{
#ifdef __ANDROID__
    std::lock_guard<std::mutex> l(gl.winLock);
    if (gl.winNext) ANativeWindow_release(gl.winNext);
    gl.winNext = window;
    gl.winPending = true;
#endif
}

void pk_nds_gl_capture(bool on) { gl.capture = on; }

const uint32_t* pk_nds_gl_captured(int* w, int* h)
{
    *w = gl.capturedW;
    *h = gl.capturedH;
    return gl.captured.empty() ? nullptr : gl.captured.data();
}

void pk_nds_gl_describe(NDS* nds, char* out, int cap)
{
    if (cap > 0) out[0] = 0;
    if (!gl.renderer || !nds || cap <= 0) return;
    makeCurrent();
    GPU& gpu = nds->GPU;
    const GLenum before = glGetError();
    const GLRenderer::View& v = gl.shownView;
    const int vw = v.ViewW * v.Scale, vh = v.ViewH * v.Scale;
    uint32_t p3[5] = {}, p2[5] = {};
    const auto* lines = (const uint32_t*) gpu.Framebuffer[gpu.FrontBuffer][0].get();
    GLuint fbo = 0;
    glGenFramebuffers(1, &fbo);
    glBindFramebuffer(GL_FRAMEBUFFER, fbo);
    glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, gl.renderer->GetColorTexture(gl.shownColor), 0);
    const GLenum status = glCheckFramebufferStatus(GL_FRAMEBUFFER);
    glPixelStorei(GL_PACK_ALIGNMENT, 4);
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
    for (int i = 0; i < 5; i++) {
        if (status == GL_FRAMEBUFFER_COMPLETE && vw > 0 && vh > 0)
            glReadPixels(vw * (2 * i + 1) / 10, vh * (2 * i + 1) / 10, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, &p3[i]);
        if (lines) p2[i] = lines[(192 * (2 * i + 1) / 10) * (256 * 3 + 1) + 256 * (2 * i + 1) / 10];
    }
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glDeleteFramebuffers(1, &fbo);
    const GLenum after = glGetError();
    snprintf(out, (size_t) cap, "gpu: dispA=%08X dispB=%08X bright=%04X/%04X polys=%u view=%dx%d@%d gl=%04X/%04X fbo=%04X win=%dx%d "
        "3d=%08X,%08X,%08X,%08X,%08X 2d=%08X,%08X,%08X,%08X,%08X", gpu.GPU2D_A.DispCnt, gpu.GPU2D_B.DispCnt,
        gpu.GPU2D_A.MasterBrightness, gpu.GPU2D_B.MasterBrightness, gpu.GPU3D.RenderNumPolygons, v.ViewW, v.ViewH, v.Scale,
        before, after, status, gl.winW, gl.winH, p3[0], p3[1], p3[2], p3[3], p3[4], p2[0], p2[1], p2[2], p2[3], p2[4]);
}

bool pk_nds_gl_frame(NDS* nds, int x, int y, int w, int h, uint32_t* top, uint32_t* bottom, int main)
{
    if (!gl.renderer || !gl.prog) return false;
    GPU& gpu = nds->GPU;
    int fb = gpu.FrontBuffer;
    if (!gpu.Framebuffer[fb][0] || !gpu.Framebuffer[fb][1]) return false;

    glDisable(GL_DEPTH_TEST);
    glDisable(GL_STENCIL_TEST);
    glDisable(GL_BLEND);
    glDisable(GL_SCISSOR_TEST);
    glColorMaski(0, GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
    glUseProgram(gl.prog);
    glBindVertexArray(gl.vao);

    // The frame's 2D lines, both screens (double-buffered texture so upload doesn't stall on the prior frame).
    gl.screenTexNext ^= 1;
    glActiveTexture(GL_TEXTURE0);
    glBindTexture(GL_TEXTURE_2D, gl.screenTex[gl.screenTexNext]);
    glPixelStorei(GL_UNPACK_ALIGNMENT, 4);
    glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 256 * 3 + 1, 192, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE, gpu.Framebuffer[fb][main].get());
    if (bottom)
        glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 192, 256 * 3 + 1, 192, GL_RGBA_INTEGER, GL_UNSIGNED_BYTE, gpu.Framebuffer[fb][main ^ 1].get());
    // Its 3D.
    const GLRenderer::View& v = gl.shownView;
    glActiveTexture(GL_TEXTURE1);
    glBindTexture(GL_TEXTURE_2D, gl.renderer->GetColorTexture(gl.shownColor));
    glUniform4i(gl.u3DView, v.OffX, v.OffY, v.ViewW, v.ViewH);
    glUniform1i(gl.u3DScale, v.Scale);
    // EXPAND's margins.
    PkNdsWidePlan plan;
    pk_nds_wide_plan(&plan);
    glActiveTexture(GL_TEXTURE2);
    glBindTexture(GL_TEXTURE_2D, gl.planTex);
    int px0 = std::max(plan.x0, x), py0 = std::max(plan.y0, y);
    int px1 = std::min(plan.x1, x + w), py1 = std::min(plan.y1, y + h);
    if (plan.valid && px1 > px0 && py1 > py0) {
        int pw = px1 - px0, ph = py1 - py0;
        if (plan.uniform3D) {
            glUniform1i(gl.uPlanUniform, 1);
        } else {
            glUniform1i(gl.uPlanUniform, 0);
            if (pw > gl.planW || ph > gl.planH) {
                gl.planW = std::max(pw, gl.planW);
                gl.planH = std::max(ph, gl.planH);
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, gl.planW, gl.planH, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
                gl.planShadowValid = false;
            }
            const size_t totalWords = (size_t) pw * ph;
            bool same = gl.planShadowValid && gl.planShadowW == pw && gl.planShadowH == ph &&
                gl.planShadowX0 == px0 && gl.planShadowY0 == py0 && gl.planShadow.size() == totalWords;
            if (same) {
                const uint32_t* shadow = gl.planShadow.data();
                const int leftW = px0 < 0 ? std::min(pw, -px0) : 0;
                const int rightStart = W - px0;
                const int rightW = px1 > W ? std::min(pw, px1 - W) : 0;
                for (int r = 0; r < ph; r++) {
                    const int gy = py0 + r;
                    const uint32_t* src = plan.px + (ptrdiff_t) gy * plan.stride + px0;
                    const uint32_t* sh = shadow + (size_t) r * pw;
                    if (gy >= 0 && gy < H) {
                        if (leftW > 0 && memcmp(sh, src, (size_t) leftW * sizeof(uint32_t)) != 0) { same = false; break; }
                        if (rightW > 0 && rightStart >= 0 && memcmp(sh + rightStart, src + rightStart, (size_t) rightW * sizeof(uint32_t)) != 0) { same = false; break; }
                    } else if (memcmp(sh, src, (size_t) pw * sizeof(uint32_t)) != 0) {
                        same = false;
                        break;
                    }
                }
            }
            if (!same) {
                const size_t rowBytes = (size_t) pw * sizeof(uint32_t);
                gl.planShadow.resize(totalWords);
                uint32_t* shadow = gl.planShadow.data();
                for (int r = 0; r < ph; r++) {
                    const uint32_t* src = plan.px + (ptrdiff_t) (py0 + r) * plan.stride + px0;
                    memcpy(shadow + (size_t) r * pw, src, rowBytes);
                }
                gl.planShadowX0 = px0;
                gl.planShadowY0 = py0;
                gl.planShadowW = pw;
                gl.planShadowH = ph;
                gl.planShadowValid = true;
                glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, pw, ph, GL_RGBA, GL_UNSIGNED_BYTE, shadow);
            }
        }
        glUniform4i(gl.uPlanRect, px0, py0, pw, ph);
        glUniform3i(gl.uBackdrop, (GLint) (plan.backdrop & 0x3F), (GLint) ((plan.backdrop >> 8) & 0x3F),
            (GLint) ((plan.backdrop >> 16) & 0x3F));
        glUniform4i(gl.uBlend, (GLint) plan.blendCnt, (GLint) plan.eva, (GLint) plan.evb, (GLint) plan.brightness);
        glUniform2i(gl.uFx, (GLint) plan.fx, (GLint) plan.fxTargets);
    } else {
        glUniform1i(gl.uPlanUniform, 0);
        glUniform4i(gl.uPlanRect, 0, 0, 0, 0);
    }

    // 1x readback (both screens when bottom is needed, top screen only when hidden), pipelined via 2 PBOs.
    const bool wantBottom = bottom != nullptr;
    const int readH = wantBottom ? H * 2 : H;
    glBindFramebuffer(GL_FRAMEBUFFER, gl.copyFbo);
    const GLenum copyAtt = GL_COLOR_ATTACHMENT0;
    glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, &copyAtt);
    glViewport(0, 0, W, readH);
    compose(0, 0, W, (float) readH, false, wantBottom);
    int prev = gl.pboNext ^ 1;
    glBindBuffer(GL_PIXEL_PACK_BUFFER, gl.pbo[gl.pboNext]);
    glReadPixels(0, 0, W, readH, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
    gl.pboFull[gl.pboNext] = true;
    gl.pboHasBottom[gl.pboNext] = wantBottom;
    const int slot = pk::nds::readbackSlot(gl.pboNext, gl.pboFull[prev], gl.pboHasBottom[prev], wantBottom);
    glBindBuffer(GL_PIXEL_PACK_BUFFER, gl.pbo[slot]);
    const size_t mapBytes = (size_t) W * readH * sizeof(uint32_t);
    auto* px = (const uint32_t*) glMapBufferRange(GL_PIXEL_PACK_BUFFER, 0, mapBytes, GL_MAP_READ_BIT);
    bool copied = false;
    if (px) {
        if (top) memcpy(top, px, W * H * 4);
        if (bottom) memcpy(bottom, px + W * H, W * H * 4);
        copied = glUnmapBuffer(GL_PIXEL_PACK_BUFFER) == GL_TRUE;
    }
    glBindBuffer(GL_PIXEL_PACK_BUFFER, 0);
    if (!copied) {
        // A failed map or invalidated mapping must not republish the pixels from before the view closed.
        if (top) glReadPixels(0, 0, W, H, GL_RGBA, GL_UNSIGNED_BYTE, top);
        if (bottom) glReadPixels(0, H, W, H, GL_RGBA, GL_UNSIGNED_BYTE, bottom);
    }
    gl.pboNext = prev;

    // The screen's window at the 3D's scale (lower where it would be too big) into the SurfaceTexture.
    bool presented = false;
    int s = std::max(1, v.Scale);
    while (s > 1 && ((long long) w * h * s * s > OUT_BUDGET || w * s > gl.maxTexture || h * s > gl.maxTexture)) s--;
    int ow = w * s, oh = h * s;
    if (gl.capture && w > 0 && h > 0) {
        if (!gl.capFbo || gl.capW != ow || gl.capH != oh) {
            if (!gl.capFbo) {
                glGenFramebuffers(1, &gl.capFbo);
                glGenTextures(1, &gl.capTex);
            }
            glBindTexture(GL_TEXTURE_2D, gl.capTex);
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, ow, oh, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
            glBindFramebuffer(GL_FRAMEBUFFER, gl.capFbo);
            glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, gl.capTex, 0);
            gl.capW = ow;
            gl.capH = oh;
        }
        glBindFramebuffer(GL_FRAMEBUFFER, gl.capFbo);
        glViewport(0, 0, ow, oh);
        compose((float) x, (float) y, (float) w, (float) h, false, false);
        gl.captured.resize((size_t) ow * oh);
        glReadPixels(0, 0, ow, oh, GL_RGBA, GL_UNSIGNED_BYTE, gl.captured.data());
        gl.capturedW = ow;
        gl.capturedH = oh;
    }
#ifdef __ANDROID__
    if (gl.winSurf != EGL_NO_SURFACE && w > 0 && h > 0) {
        // A new size takes from the next buffer the window hands out: this frame may still come at the last size,
        // which the frame's info says (the view scales either to the window's place).
        if (gl.winW != ow || gl.winH != oh) {
            gl.winW = ow;
            gl.winH = oh;
            ANativeWindow_setBuffersGeometry(gl.win, ow, oh, WINDOW_FORMAT_RGBA_8888);
        }
        EGLint sw = 0, sh = 0;
        eglQuerySurface(gl.dpy, gl.winSurf, EGL_WIDTH, &sw);
        eglQuerySurface(gl.dpy, gl.winSurf, EGL_HEIGHT, &sh);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, sw, sh);
        compose((float) x, (float) y, (float) w, (float) h, true, false);
        int64_t ts = nowNanos();
        if (gl.presentationTime) gl.presentationTime(gl.dpy, gl.winSurf, ts);
        {
            std::lock_guard<std::mutex> l(gl.infoLock);
            Info& in = gl.info[gl.infoNext];
            gl.infoNext = (gl.infoNext + 1) % 16;
            in.ts = ts;
            in.v[0] = x; in.v[1] = y; in.v[2] = w; in.v[3] = h; in.v[4] = sw; in.v[5] = sh;
        }
        presented = eglSwapBuffers(gl.dpy, gl.winSurf);
        if (!presented) {
            // The SurfaceTexture went (the view's context was replaced): its successor comes through set_window.
            LOGI("eglSwapBuffers: %s - window dropped", eglErr());
            dropWindowSurface();
        }
    }
#endif
#ifdef PK_NDS_GL_IOS
    if (w > 0 && h > 0) {
        int idx = -1;
        {
            std::lock_guard<std::mutex> l(gl.iosLock);
            for (int n = 0; n < Gl::IOS_SLOTS; n++) {
                int cand = (gl.iosNext + n) % Gl::IOS_SLOTS;
                if (gl.iosSlots[cand].refs == 0) {
                    idx = cand;
                    break;
                }
            }
        }
        if (idx >= 0) {
            Gl::IosSlot& slot = gl.iosSlots[idx];
            if (ensureIosSlot(slot, ow, oh)) {
                glBindFramebuffer(GL_FRAMEBUFFER, slot.fbo);
                const GLenum slotAtt = GL_COLOR_ATTACHMENT0;
                glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, &slotAtt);
                glViewport(0, 0, ow, oh);
                compose((float) x, (float) y, (float) w, (float) h, false, false);
                uint64_t signaled = 0;
                if (gl.metalSharedEventSync) {
                    const uint64_t nextVal = gl.iosSharedEventValue + 1;
                    EGLSync sync = EGL_NO_SYNC;
                    if (gl.iosSharedEvent) {
                        const EGLAttrib attribs[] = {
                            EGL_SYNC_METAL_SHARED_EVENT_OBJECT_ANGLE, (EGLAttrib) (uintptr_t) gl.iosSharedEvent,
                            EGL_SYNC_METAL_SHARED_EVENT_SIGNAL_VALUE_LO_ANGLE, (EGLAttrib) (nextVal & 0xFFFFFFFFULL),
                            EGL_SYNC_METAL_SHARED_EVENT_SIGNAL_VALUE_HI_ANGLE, (EGLAttrib) (nextVal >> 32),
                            EGL_NONE,
                        };
                        sync = eglCreateSync(gl.dpy, EGL_SYNC_METAL_SHARED_EVENT_ANGLE, attribs);
                    } else {
                        const EGLAttrib attribs[] = {
                            EGL_SYNC_METAL_SHARED_EVENT_SIGNAL_VALUE_LO_ANGLE, (EGLAttrib) (nextVal & 0xFFFFFFFFULL),
                            EGL_SYNC_METAL_SHARED_EVENT_SIGNAL_VALUE_HI_ANGLE, (EGLAttrib) (nextVal >> 32),
                            EGL_NONE,
                        };
                        sync = eglCreateSync(gl.dpy, EGL_SYNC_METAL_SHARED_EVENT_ANGLE, attribs);
                        if (sync != EGL_NO_SYNC) {
                            void* ev = gl.copyMetalSharedEvent(gl.dpy, sync);
                            if (ev) {
                                std::lock_guard<std::mutex> l(gl.iosLock);
                                gl.iosSharedEvent = ev;
                            } else {
                                LOGE("eglCopyMetalSharedEventANGLE: %s - falling back to glFinish", eglErr());
                                eglDestroySync(gl.dpy, sync);
                                sync = EGL_NO_SYNC;
                            }
                        }
                    }
                    if (sync != EGL_NO_SYNC) {
                        glFlush();
                        eglDestroySync(gl.dpy, sync);
                        gl.iosSharedEventValue = nextVal;
                        signaled = nextVal;
                    } else {
                        LOGE("EGL_SYNC_METAL_SHARED_EVENT_ANGLE: %s - falling back to glFinish", eglErr());
                        glFinish();
                    }
                } else {
                    glFinish();
                }
                {
                    std::lock_guard<std::mutex> l(gl.iosLock);
                    slot.signalValue = signaled;
                    gl.iosShown = idx;
                    gl.iosShownInfo[0] = x;
                    gl.iosShownInfo[1] = y;
                    gl.iosShownInfo[2] = w;
                    gl.iosShownInfo[3] = h;
                    gl.iosShownInfo[4] = ow;
                    gl.iosShownInfo[5] = oh;
                    gl.iosNext = (idx + 1) % Gl::IOS_SLOTS;
                }
                presented = true;
            } else {
                // Persistent EGL/IOSurface allocation failure: fall back to 1x software 3D.
                glBindVertexArray(0);
                glBindFramebuffer(GL_FRAMEBUFFER, 0);
                glActiveTexture(GL_TEXTURE0);
                gl.supported = 0;
                pk_nds_gl_set_scale(nds, 1);
                return false;
            }
        }
    }
#endif
    glBindVertexArray(0);
    glUseProgram(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glActiveTexture(GL_TEXTURE0);
    return presented;
}

bool pk_nds_gl_frame_info(int64_t timestamp, int32_t out[6])
{
    std::lock_guard<std::mutex> l(gl.infoLock);
    for (const Info& in : gl.info) {
        if (in.ts != timestamp) continue;
        memcpy(out, in.v, sizeof(in.v));
        return true;
    }
    // Not one of ours (a driver that doesn't pass presentation times on): the newest frame's, close enough.
    const Info& newest = gl.info[(gl.infoNext + 15) % 16];
    if (newest.ts < 0) return false;
    memcpy(out, newest.v, sizeof(newest.v));
    return true;
}

#ifdef __APPLE__
void* pk_nds_gl_iosurface_acquire(int32_t out[6], int64_t* outToken, void** outSharedEvent, uint64_t* outSignalValue)
{
    if (outSharedEvent) *outSharedEvent = nullptr;
    if (outSignalValue) *outSignalValue = 0;
#ifdef PK_NDS_GL_IOS
    std::lock_guard<std::mutex> l(gl.iosLock);
    if (gl.iosShown < 0 || gl.iosShown >= Gl::IOS_SLOTS) return nullptr;
    Gl::IosSlot& s = gl.iosSlots[gl.iosShown];
    if (!s.surface) return nullptr;
    s.refs++;
    if (out) memcpy(out, gl.iosShownInfo, sizeof(gl.iosShownInfo));
    if (outToken) *outToken = (int64_t) ((gl.iosGen << 4) | (uint64_t) gl.iosShown);
    if (s.signalValue != 0 && gl.iosSharedEvent) {
        if (outSharedEvent) *outSharedEvent = (void*) CFRetain(gl.iosSharedEvent);
        if (outSignalValue) *outSignalValue = s.signalValue;
    }
    return (void*) s.surface;
#else
    (void) out;
    (void) outToken;
    return nullptr;
#endif
}

void pk_nds_gl_iosurface_release(int64_t token)
{
#ifdef PK_NDS_GL_IOS
    std::lock_guard<std::mutex> l(gl.iosLock);
    uint64_t gen = (uint64_t) token >> 4;
    int slot = (int) (token & 0xF);
    if (gen != gl.iosGen) return;
    if (slot >= 0 && slot < Gl::IOS_SLOTS && gl.iosSlots[slot].refs > 0) {
        gl.iosSlots[slot].refs--;
    }
#else
    (void) token;
#endif
}

void pk_nds_gl_disable(NDS* nds)
{
#ifdef PK_NDS_GL_IOS
    gl.supported = 0;
    if (nds) pk_nds_gl_set_scale(nds, 1);
#else
    (void) nds;
#endif
}
#endif
