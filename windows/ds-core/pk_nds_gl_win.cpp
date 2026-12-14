// See pk_nds_gl.h. The Windows build of the app's GPU renderer: melonDS's OpenGL renderer at 2x to 8x (DS RESOLUTION)
// through a hidden WGL context of our own, and our compositor putting the 2D lines over the 3D, EXPAND's margins by
// their plan. Where pk_nds_gl.cpp uses EGL and a SurfaceTexture, this uses an offscreen framebuffer: frames are read
// back and the core shows them through its own canvas (the frontend's window is the host's, not GL's).
//
// The compositor's colour maths are melonDS's own (its GL compositor and the soft renderer's blends for EXPAND's
// margins, pk_nds_wide.cpp's composed()), in one shader, as the Android path's.
#include "pk_nds_gl.h"
#include "pk_nds_wide.h"

#include <NDS.h>
#include <GPU.h>
#include <GPU3D_OpenGL.h>
#include <GPU3D_Soft.h>

#include <windows.h>

#include <algorithm>
#include <cstdio>
#include <cstring>
#include <memory>
#include <vector>

using namespace melonDS;

// wglCreateContextAttribsARB (the WGL_ARB_create_context extension): mingw's headers may not carry it.
#ifndef WGL_CONTEXT_MAJOR_VERSION_ARB
#define WGL_CONTEXT_MAJOR_VERSION_ARB 0x2091
#define WGL_CONTEXT_MINOR_VERSION_ARB 0x2092
#define WGL_CONTEXT_PROFILE_MASK_ARB 0x9126
#define WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB 0x00000002
#endif
typedef HGLRC(WINAPI* PfnWglCreateContextAttribs)(HDC, HGLRC, const int*);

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

    HWND hwnd = nullptr;
    HDC dc = nullptr;
    HGLRC rc = nullptr;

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
    NDS* ds = nullptr;
    GLint uWin = -1, uFlip = -1, u3DView = -1, u3DScale = -1, uPlanRect = -1, uBoth = -1, uBackdrop = -1, uBlend = -1,
          uFx = -1;
};

Gl gl;

LRESULT CALLBACK wnd_proc(HWND hwnd, UINT msg, WPARAM wp, LPARAM lp) { return DefWindowProcA(hwnd, msg, wp, lp); }

bool make_current()
{
    if (!gl.dc || !gl.rc) return false;
    return wglMakeCurrent(gl.dc, gl.rc) != 0;
}

// A hidden window and a WGL context (3.3, compatibility: melonDS's shaders are GLSL 1.40), once per process.
bool ensure_gl()
{
    if (gl.rc) return make_current();
    if (gl.supported == 0) return false;
    gl.supported = 0;
    HINSTANCE inst = GetModuleHandleA(nullptr);
    static bool classReady = false;
    if (!classReady) {
        WNDCLASSA wc {};
        wc.lpfnWndProc = wnd_proc;
        wc.hInstance = inst;
        wc.lpszClassName = "PokeDaisyDSCoreGL";
        if (!RegisterClassA(&wc) && GetLastError() != ERROR_CLASS_ALREADY_EXISTS) {
            fprintf(stderr, "DS RESOLUTION: no window class (%lu)\n", GetLastError());
            return false;
        }
        classReady = true;
    }
    gl.hwnd = CreateWindowExA(0, "PokeDaisyDSCoreGL", "PokeDaisy DS GL", WS_OVERLAPPEDWINDOW, 0, 0, 32, 32, nullptr,
                              nullptr, inst, nullptr);
    if (!gl.hwnd) {
        fprintf(stderr, "DS RESOLUTION: no GL window (%lu)\n", GetLastError());
        return false;
    }
    gl.dc = GetDC(gl.hwnd);
    PIXELFORMATDESCRIPTOR pfd {};
    pfd.nSize = sizeof pfd;
    pfd.nVersion = 1;
    pfd.dwFlags = PFD_DRAW_TO_WINDOW | PFD_SUPPORT_OPENGL | PFD_DOUBLEBUFFER;
    pfd.iPixelType = PFD_TYPE_RGBA;
    pfd.cColorBits = 32;
    pfd.cDepthBits = 24;
    pfd.cStencilBits = 8;
    const int format = ChoosePixelFormat(gl.dc, &pfd);
    if (!format || !SetPixelFormat(gl.dc, format, &pfd)) {
        fprintf(stderr, "DS RESOLUTION: no pixel format\n");
        return false;
    }
    HGLRC legacy = wglCreateContext(gl.dc);
    if (!legacy) {
        fprintf(stderr, "DS RESOLUTION: no GL context\n");
        return false;
    }
    wglMakeCurrent(gl.dc, legacy);
    auto create = (PfnWglCreateContextAttribs) wglGetProcAddress("wglCreateContextAttribsARB");
    HGLRC modern = nullptr;
    if (create) {
        const int attribs[] = {WGL_CONTEXT_MAJOR_VERSION_ARB, 3, WGL_CONTEXT_MINOR_VERSION_ARB, 3,
                               WGL_CONTEXT_PROFILE_MASK_ARB, WGL_CONTEXT_COMPATIBILITY_PROFILE_BIT_ARB, 0};
        modern = create(gl.dc, nullptr, attribs);
    }
    if (modern) {
        wglMakeCurrent(gl.dc, modern);
        wglDeleteContext(legacy);
        gl.rc = modern;
    } else {
        gl.rc = legacy;
    }
    if (!gladLoadGLLoader((GLADloadproc) wglGetProcAddress)) {
        fprintf(stderr, "DS RESOLUTION: glad didn't load\n");
        wglMakeCurrent(nullptr, nullptr);
        wglDeleteContext(gl.rc);
        gl.rc = nullptr;
        return false;
    }
    const char* version = (const char*) glGetString(GL_VERSION);
    GLint major = 0, minor = 0;
    glGetIntegerv(GL_MAJOR_VERSION, &major);
    glGetIntegerv(GL_MINOR_VERSION, &minor);
    if (major < 3 || (major == 3 && minor < 3)) {
        fprintf(stderr, "DS RESOLUTION: OpenGL %d.%d is older than 3.3\n", major, minor);
        wglMakeCurrent(nullptr, nullptr);
        wglDeleteContext(gl.rc);
        gl.rc = nullptr;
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

inline uint32_t argb(uint32_t rgba) { return 0xFF000000u | ((rgba & 0xFFu) << 16) | (rgba & 0xFF00u) | ((rgba >> 16) & 0xFFu); }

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
    if (!ensure_gl() || !ensure_compositor()) return pk_nds_gl_set_scale(nds, 1);
    if (!gl.renderer) {
        std::unique_ptr<GLRenderer> r = GLRenderer::New();
        if (!r) {
            fprintf(stderr, "DS RESOLUTION: melonDS's OpenGL renderer didn't start\n");
            gl.supported = 0;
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
    if (gl.supported < 0) ensure_gl();
    return gl.supported == 1 ? 1 : 0;
}

void pk_nds_gl_end(NDS* nds)
{
    if (!gl.rc) return;
    make_current();
    if (nds && gl.renderer) pk_nds_gl_set_scale(nds, 1);
    drop_compositor();
    wglMakeCurrent(nullptr, nullptr);
    if (gl.rc) wglDeleteContext(gl.rc);
    gl.rc = nullptr;
    if (gl.dc && gl.hwnd) ReleaseDC(gl.hwnd, gl.dc);
    gl.dc = nullptr;
    if (gl.hwnd) DestroyWindow(gl.hwnd);
    gl.hwnd = nullptr;
    gl.scale = 1;
    gl.supported = -1;
}

void pk_nds_gl_begin_frame()
{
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
// BananaDS's own hooks (pk_nds_cores.h declares them with C linkage): that third DS core isn't built for Windows.
void pk_ndsb_set_window(struct ANativeWindow*) {}
void pk_ndsb_set_wild_rates(const int32_t*, int) {}
}

bool pk_nds_gl_frame(NDS* nds, int x, int y, int w, int h, uint32_t* top, uint32_t* bottom)
{
    if (!gl.renderer || !gl.prog || !nds) return false;
    gl.ds = nds;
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
            static std::vector<uint32_t> both;
            both.resize((size_t) W * H * 2);
            glReadPixels(0, 0, W, H * 2, GL_RGBA, GL_UNSIGNED_BYTE, both.data());
            memcpy(top, both.data(), (size_t) W * H * 4);
            memcpy(bottom, both.data() + (size_t) W * H, (size_t) W * H * 4);
        }
    }
    glBindVertexArray(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glActiveTexture(GL_TEXTURE0);
    return true;
}

bool pk_nds_gl_window(int x, int y, int w, int h, int outW, int outH, uint32_t* out)
{
    if (!gl.ds || !gl.renderer || !gl.prog || !out || w <= 0 || h <= 0 || outW <= 0 || outH <= 0) return false;
    if (!make_current()) return false;
    if (!bind_frame(gl.ds, (float) x, (float) y, (float) w, (float) h)) return false;
    int haveW = gl.winW, haveH = gl.winH;
    GLuint fbo = gl.winFbo, tex = gl.winTex;
    if (!target(fbo, tex, haveW, haveH, outW, outH)) return false;
    gl.winFbo = fbo;
    gl.winTex = tex;
    gl.winW = haveW;
    gl.winH = haveH;
    compose((float) x, (float) y, (float) w, (float) h, false, false);
    static std::vector<uint32_t> pixels;
    pixels.resize((size_t) outW * outH);
    glReadPixels(0, 0, outW, outH, GL_RGBA, GL_UNSIGNED_BYTE, pixels.data());
    for (size_t i = 0; i < pixels.size(); ++i) out[i] = argb(pixels[i]);
    glBindVertexArray(0);
    glBindFramebuffer(GL_FRAMEBUFFER, 0);
    glActiveTexture(GL_TEXTURE0);
    return true;
}
