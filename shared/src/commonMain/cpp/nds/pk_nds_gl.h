// A DS game's 3D on the GPU: melonDS's OpenGL renderer (ported to OpenGL ES 3.2 in our patch) at 2x to 8x the DS's
// resolution, EXPAND's margins drawn with the screen as one picture (pk_nds_wide.h's GPU mode), and our own compositor
// putting the 2D lines over it - the screen's window into the game screen's SurfaceTexture at the 3D's resolution, both
// screens at 1x for everything that reads the picture (the bottom display, thumbnails, EXPAND's edge checks).
//
// The OpenGL context lives on the emu thread (melonDS draws the 3D in the middle of its frame, at line 215) and stays
// current there; frames reach EmulatorView through the SurfaceTexture, so the two contexts share nothing.
#pragma once

#include <cstdint>

struct ANativeWindow;
namespace melonDS { class NDS; }

/** Switches [nds] to the GPU renderer at [scale] texels a DS pixel (2-8), or back to the software renderer ([scale] < 2).
 * Emu thread, between frames. Returns the scale now in effect: 1 = software (asked for, or no OpenGL ES 3.2 here). */
int pk_nds_gl_set_scale(melonDS::NDS* nds, int scale);

/** The scale in effect (1: software). */
int pk_nds_gl_scale();

/** Whether the GPU renderer can run here: -1 not tried yet, 0 no (no OpenGL ES 3.2, or it failed to start), 1 yes. */
int pk_nds_gl_supported();

/** Before [nds] goes: back to the software renderer, everything of ours released. Emu thread. */
void pk_nds_gl_end(melonDS::NDS* nds);

/** Makes the context current on this thread before a frame runs (melonDS draws the 3D during it). Emu thread. */
void pk_nds_gl_begin_frame();

/** The game screen's window to put frames into (EmulatorView's SurfaceTexture), or null; takes the reference. Any
 * thread: picked up before the next frame is put out. */
void pk_nds_gl_set_window(ANativeWindow* window);

/** After a drawn frame: composes it - the top screen's window [x, x + w) x [y, y + h) in DS pixels, EXPAND's margins
 * by its plan - into the window at the 3D's scale, and the requested screens at 1x into [top] / [bottom] (RGBA, 256 x 192).
 * A null [bottom] omits the touch screen. The copy lags one drawn frame except on startup or when the
 * previous readback lacks a requested screen. [main] 1: the DS's lower screen is the one called top (pk_nds_plays_lower).
 * Returns whether the window got the frame. */
bool pk_nds_gl_frame(melonDS::NDS* nds, int x, int y, int w, int h, uint32_t* top, uint32_t* bottom, int main = 0);

/** A host whose canvas is the window itself (the Windows core's DS RESOLUTION): the frame's window [x, x + w) x [y, y + h)
 * in DS pixels, EXPAND's margins by its plan, composed into [outW] x [outH] words at 0xAARRGGBB, the top row first. Synchronous,
 * after pk_nds_gl_frame. False when there is no GPU picture this frame. */
bool pk_nds_gl_window(int x, int y, int w, int h, int outW, int outH, uint32_t* out);

/** nds_dump (no window): each frame's window also composed offscreen and read back, for pk_nds_gl_captured - RGBA words,
 * the window's top row first, [w] x [h] texels. Null before a frame was. */
void pk_nds_gl_capture(bool on);
const uint32_t* pk_nds_gl_captured(int* w, int* h);

/** For a bug report, when the picture has stayed one colour: what the GPU picture was made of, as one line of text into
 * [out] - the DS's own display control, brightness and polygons, GL's error, and five points of the 3D picture and of the
 * 2D lines, which tell a black 3D from a black composition. Emu thread, after a frame. */
void pk_nds_gl_describe(melonDS::NDS* nds, char* out, int cap);

/** The frame presented at [timestamp] (the SurfaceTexture's): its window x, y, w, h in DS pixels and its size in
 * texels into out[6]: an unknown timestamp gets the newest frame's. False before any frame. Any thread. */
bool pk_nds_gl_frame_info(int64_t timestamp, int32_t out[6]);

#ifdef __APPLE__
/** iOS (ANGLE Metal): retains and returns the latest composited IOSurfaceRef (owned by pk_nds_gl until resize or
 * pk_nds_gl_end), writing window x, y, w, h in DS pixels and texel size ow, oh into out[6], a generation-qualified
 * lease token into *outToken, and (when EGL_ANGLE_metal_shared_event_sync is active) a +1 retained id<MTLSharedEvent>
 * into *outSharedEvent (caller releases via CFBridgingRelease/CFRelease) and its monotonic wait value into
 * *outSignalValue (otherwise null / 0, meaning glFinish already completed). Caller MUST pair every non-null return
 * with pk_nds_gl_iosurface_release(token). Emu thread. */
void* pk_nds_gl_iosurface_acquire(int32_t out[6], int64_t* outToken, void** outSharedEvent, uint64_t* outSignalValue);
/** Releases a lease token retained by pk_nds_gl_iosurface_acquire (safe from any thread; stale generations are ignored). */
void pk_nds_gl_iosurface_release(int64_t token);
/** Disables the GPU path after a persistent Metal/IOSurface interop failure, falling back to 1x software 3D. Emu thread. */
void pk_nds_gl_disable(melonDS::NDS* nds);
#endif
