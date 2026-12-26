#include "pd_wide_look.h"

#include <math.h>

#define LOOK_TAU 0.12f    // s: the view following the stick / going back
#define RETURN_TAU 0.18f  // s: the view gliding back to a player who starts walking
#define LOOK_SPEED 150.0f // game px per s at full stick
#define PLAYER_KEEP 28.0f // game px: the player's sprite stays at least this far inside
#define DEAD_ZONE 0.2f

static float dead_zone(float v) {
    float a = fabsf(v);
    if (a < DEAD_ZONE) return 0;
    float k = (a - DEAD_ZONE) / (1 - DEAD_ZONE);
    if (k > 1) k = 1;
    return v < 0 ? -k : k;
}

static void spring(struct pd_wide_look* l, float tx, float ty, float dt, float tau) {
    float k = 1 - expf(-dt / tau);
    l->x += (tx - l->x) * k;
    l->y += (ty - l->y) * k;
    const float ox = l->x - tx, oy = l->y - ty; // (hypotf would tie the ARM Linux cores to glibc 2.35)
    if (ox * ox + oy * oy < 0.05f * 0.05f) {
        l->x = tx;
        l->y = ty;
    }
}

void pd_wide_look_step(struct pd_wide_look* l, float sx, float sy, bool walking, bool close, int w, int h, int frameW,
                       int frameH, float dt, int* dx, int* dy) {
    sx = dead_zone(sx);
    sy = dead_zone(sy);
    const bool stick = sx != 0 || sy != 0;
    if (close) {
        spring(l, 0, 0, dt, LOOK_TAU);
    } else if (walking && stick) {
        float mx = w / 2.0f - PLAYER_KEEP, my = h / 2.0f - PLAYER_KEEP;
        spring(l, sx * (mx > 0 ? mx : 0), sy * (my > 0 ? my : 0), dt, LOOK_TAU);
    } else if (walking) {
        spring(l, 0, 0, dt, RETURN_TAU);
    } else if (stick) {
        l->x += sx * LOOK_SPEED * dt;
        l->y += sy * LOOK_SPEED * dt;
    }
    // As far as a screen's worth of map past the game's own view each way.
    const float limX = w > frameW ? (float) w : (float) frameW, limY = h > frameH ? (float) h : (float) frameH;
    if (l->x < -limX) l->x = -limX;
    if (l->x > limX) l->x = limX;
    if (l->y < -limY) l->y = -limY;
    if (l->y > limY) l->y = limY;
    *dx = (int) lroundf(l->x);
    *dy = (int) lroundf(l->y);
}
