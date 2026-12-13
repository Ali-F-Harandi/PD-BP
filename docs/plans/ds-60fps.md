# 60 fps DS 3D (in-between frames)

Status: planned (2026-11-30). Research first.

The DS games draw their 3D world at 30 fps (every other frame). A smoother picture needs frames in between that the
game never drew. This is research: it may turn out not to look right enough to ship.

## Options

1. Render the 3D scene again at the in-between time from the game's own data: melonDS's GPU3D keeps the polygon list of
   the frame it drew; with the previous frame's list, matched polygon by polygon (same texture, same vertex count, in
   order), each vertex placed half way between the two. Exact where the lists match (the overworld camera, walking
   characters), a fallback to the last frame where they don't (a scene change, particles).
2. Motion-compensated frame blending on the finished picture (optical flow): no game knowledge, but smears the pixel
   art of the 2D layers; probably not acceptable for this app's look.

Option 1 is the one to try. Both work only on the OpenGL renderer path (DS RESOLUTION, `pk_nds_gl.cpp`): the software
renderer stays 30 fps.

## Steps

1. Measure: dump two consecutive 3D polygon lists headless (nds_dump `NDS_DUMP_GL`), see how often they match polygon
   for polygon in HeartGold's overworld and in battles.
2. A prototype in nds_dump: draw the in-between list and write both frames as PNGs; look at walking, turning, the
   camera's pans and a battle's intro.
3. The 2D layers and the HUD: unchanged on the in-between frame (they move at the game's rate anyway).
4. Pacing: the in-between frame shown half a frame later; latency rises by half a frame. A setting (60 FPS, off by
   default) if it goes ahead.

## Risks

- Polygon lists that don't line up (sorted by depth, culled) make matching unreliable.
- Cost on weak devices: a second 3D render per frame.
