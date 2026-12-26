/* The web companion (web.h): a tiny HTTP server in the host that hands the core's companion screen to a browser on the
 * local network. The page is one file and the picture is a BMP (no encoder needed); a phone on the same Wi-Fi opens
 * http://<this PC>:8422/ and sees the companion in the middle with the game's controls beside it. It is a second
 * screen: the core draws the companion for the page every frame, whether or not the player has it open in the game, and
 * a tap on the page works that same companion without pressing a game button or changing the PC's picture. The core
 * takes the tap through PD_ENV_WEB_COMPANION, not the frontend pointer. The page's buttons go the other way, through
 * web_game_buttons, into the host's joypad for the running core.
 * Every path starts with a code made anew each time the server starts (/<code>/...), so only a device that was given
 * the address can read or tap: a web page in some browser on the network can't guess it. Requests name the server by
 * its IP address (a Host that is a name could be a DNS rebinding page), and a tap is a POST. This is for a network the
 * player trusts: it has no password, and any device that can reach the port can tap or press the controls. */
#ifdef _WIN32
#define _CRT_RAND_S // rand_s: the system's random numbers
#endif
#include "web.h"

#ifdef _WIN32
#ifndef WIN32_LEAN_AND_MEAN
#define WIN32_LEAN_AND_MEAN
#endif
#include <winsock2.h>
#include <ws2tcpip.h>
#ifdef __MINGW32__
int __cdecl rand_s(unsigned int *randomValue); // the C runtime exports it; MinGW's stdlib.h doesn't always declare it
#endif
typedef SOCKET pd_sock;
#define PD_INVALID_SOCKET INVALID_SOCKET
#define pd_close_socket closesocket
#else
#include <arpa/inet.h>
#include <fcntl.h>
#include <ifaddrs.h>
#include <net/if.h>
#include <netinet/in.h>
#include <sys/select.h>
#include <sys/socket.h>
#include <unistd.h>
typedef int pd_sock;
#define PD_INVALID_SOCKET (-1)
#define pd_close_socket close
#endif

#include <SDL.h>
#ifdef _MSC_VER
#define strncasecmp _strnicmp
#elif !defined(_WIN32)
#include <strings.h>
#endif
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define WEB_DEFAULT_PORT 8422

static volatile int running;
static pd_sock listener = PD_INVALID_SOCKET;
static SDL_Thread *server;
static SDL_mutex *lock;
static int port = WEB_DEFAULT_PORT;
static char address[96] = "127.0.0.1:8422";
static char url[128] = "http://127.0.0.1:8422/";
/* The address's code: letters and digits that read apart on a phone's keyboard (no 0 / o, 1 / l / i). */
#define CODE_LEN 8
static char code[CODE_LEN + 1];
static const char CODE_ALPHABET[] = "abcdefghjkmnpqrstuvwxyz23456789";

/* The companion picture the core last sent, copied here so the server thread can build a BMP without touching the
 * core's pixels. */
static unsigned char *frame;
static size_t frameSize;
static int frameW, frameH, framePitch, frameFormat;
static bool frameHave;
static uint32_t frameAt;

/* Where the page last tapped (0..1 over the companion picture) and whether it is holding. [tapPulse] keeps a press that
 * went down and up between two frames visible to the core, and [tapSawDown] says the core already had that press. */
static double tapX = 0.5, tapY = 0.5;
static bool tapDown, tapPulse, tapSawDown;
static uint32_t tapAt;

/* The game buttons the page holds, in libretro's RETRO_DEVICE_ID_JOYPAD_* bit order. [gamePulse] keeps a tap that went
 * down and up between two frames visible to the core for a moment. */
static unsigned gameButtons, gamePulse;
static uint32_t gameAt, pulseAt;
static int gameDs;
static int gameFf; // the page's FF button: the host runs the game fast while it is on
static uint32_t pageAt; // the last request from the page, so a closed tab doesn't leave FF on

static SDL_mutex *web_lock(void) {
  if (!lock)
    lock = SDL_CreateMutex();
  return lock;
}

/* ---- the page ----------------------------------------------------------------------------------------------- */

static const char PAGE[] =
"<!doctype html>\n"
"<html><head><meta charset=\"utf-8\">\n"
"<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no\">\n"
"<title>PokeDaisy companion</title>\n"
"<script>try{if('scrollRestoration' in history)history.scrollRestoration='manual';}catch(_){ }</script>\n"
"<style>\n"
":root{--side:clamp(92px,21vw,268px);--gap:clamp(4px,1.4vmin,16px);--pad:min(100%,clamp(96px,20vw,244px));--face:min(100%,clamp(104px,23vw,264px));--ink:#a9a9a9;--line:rgba(195,195,195,.72);--arw:clamp(5px,1.6vmin,12px)}\n"
"*{box-sizing:border-box;-webkit-user-select:none;user-select:none;-webkit-touch-callout:none;-webkit-user-drag:none}\n"
"html,body{margin:0;width:100%;height:100%;background:#000;overflow:hidden;overscroll-behavior:none;font-family:ui-monospace,SFMono-Regular,Consolas,monospace;color:var(--ink);touch-action:none}\n"
"body{position:relative}\n"
"#stage{position:absolute;left:0;top:0;width:100%;height:100%;display:grid;grid-template-columns:var(--side) minmax(0,1fr) var(--side);grid-template-rows:auto minmax(0,1fr) auto;align-items:center;justify-items:center;gap:var(--gap);padding:clamp(4px,1.2vmin,16px)}\n"
".side{grid-row:1 / span 3;display:grid;grid-template-rows:auto minmax(0,1fr);align-items:center;justify-items:center;gap:var(--gap);width:100%;height:100%;align-self:stretch;justify-self:stretch;min-width:0;min-height:0}\n"
".side.left{grid-column:1}\n"
".side.right{grid-column:3}\n"
".padwrap{display:flex;align-items:center;justify-content:center;width:100%;min-height:0}\n"
".center{display:contents}\n"
".topbar,.extras{grid-column:2;display:flex;justify-content:center;gap:var(--gap);width:100%;min-width:0}\n"
".topbar{grid-row:3;max-width:330px}\n"
".extras{grid-row:1;max-width:300px;gap:clamp(4px,1vmin,10px)}\n"
".screen{grid-column:2;grid-row:2;width:100%;height:100%;min-height:0;display:flex;align-items:center;justify-content:center;touch-action:none}\n"
"#v{display:block;width:100%;height:100%;object-fit:contain;image-rendering:pixelated;background:#000;touch-action:none;-webkit-touch-callout:none;-webkit-user-drag:none}\n"
"button.ctl{appearance:none;-webkit-appearance:none;margin:0;padding:0;color:var(--ink);background:rgba(0,0,0,.18);border:1.5px solid var(--line);box-shadow:none;outline:none;font:600 clamp(9px,1.5vmin,15px)/1 ui-monospace,SFMono-Regular,Consolas,monospace;letter-spacing:.05em;text-align:center;touch-action:none;user-select:none;-webkit-user-select:none;-webkit-tap-highlight-color:transparent;cursor:pointer;transition:background .06s,color .06s,border-color .06s}\n"
"button.ctl:focus-visible{outline:1px solid #fff;outline-offset:2px}\n"
"button.ctl.on{background:rgba(190,190,190,.32);border-color:#f0f0f0;color:#fff}\n"
".shoulder{width:min(100%,170px);height:clamp(30px,5.2vmin,50px);border-radius:999px;font-size:clamp(12px,2.2vmin,22px)}\n"
".pill{height:clamp(26px,4.5vmin,38px);border-radius:999px;padding:0 clamp(4px,1vmin,10px);min-width:0}\n"
".topbar .pill{flex:1 1 0;max-width:112px}\n"
".extra{flex:1 1 0;max-width:92px;height:clamp(26px,4.5vmin,38px);border-radius:999px;font-size:clamp(8px,1.4vmin,13px)}\n"
".dpad,.face{position:relative;aspect-ratio:1;max-width:100%}\n"
".dpad{width:var(--pad)}\n"
".face{width:var(--face)}\n"
".dpad button{position:absolute;width:34%;height:34%;border-radius:7px;font-size:0;background:rgba(0,0,0,.22)}\n"
".dpad .up{left:33%;top:0;border-bottom:0;border-radius:7px 7px 0 0}\n"
".dpad .down{left:33%;bottom:0;border-top:0;border-radius:0 0 7px 7px}\n"
".dpad .left{left:0;top:33%;border-right:0;border-radius:7px 0 0 7px}\n"
".dpad .right{right:0;top:33%;border-left:0;border-radius:0 7px 7px 0}\n"
".dpad .hub{position:absolute;left:33%;top:33%;width:34%;height:34%;background:rgba(0,0,0,.3);pointer-events:none}\n"
".dpad button:before{content:\"\";position:absolute;left:50%;top:50%;width:0;height:0;border-left:var(--arw) solid transparent;border-right:var(--arw) solid transparent;border-bottom:calc(var(--arw)*1.4) solid var(--ink);transform:translate(-50%,-50%)}\n"
".dpad .down:before{border-bottom:0;border-top:calc(var(--arw)*1.4) solid var(--ink)}\n"
".dpad .left:before{border-top:var(--arw) solid transparent;border-bottom:var(--arw) solid transparent;border-left:0;border-right:calc(var(--arw)*1.4) solid var(--ink);width:0;height:0}\n"
".dpad .right:before{border-top:var(--arw) solid transparent;border-bottom:var(--arw) solid transparent;border-right:0;border-left:calc(var(--arw)*1.4) solid var(--ink);width:0;height:0}\n"
".face button{position:absolute;width:40%;height:40%;border-radius:50%;font-size:clamp(16px,2.8vmin,32px);display:flex;align-items:center;justify-content:center}\n"
".face .x{display:flex;left:29%;top:0}\n"
".face .y{display:flex;left:0;top:29%}\n"
".face .a{display:flex;right:0;top:29%}\n"
".face .b{display:flex;left:29%;bottom:0}\n"
"@media (max-width:640px){:root{--gap:4px}.shoulder{height:28px}.pill,.extra{height:24px;font-size:8px}.face button{font-size:clamp(14px,3.4vw,20px)}.topbar .pill{max-width:100px}.extras{max-width:230px}}\n"
"@media (max-height:430px){:root{--gap:3px}#stage{padding:3px}.shoulder{height:25px;font-size:11px}.pill,.extra{height:21px;font-size:8px}.face button{font-size:clamp(13px,2.2vmin,18px)}.topbar .pill{max-width:94px}.extras{max-width:220px}}\n"
"</style></head>\n"
"<body>\n"
"<div id=\"stage\">\n"
"  <div class=\"side left\" aria-label=\"Left controls\">\n"
"    <button class=\"ctl shoulder\" data-bit=\"10\" aria-label=\"L\">L</button>\n"
"    <div class=\"padwrap\">\n"
"      <div class=\"dpad\" aria-label=\"D-pad\">\n"
"        <button class=\"ctl up\" data-bit=\"4\" aria-label=\"Up\"></button>\n"
"        <button class=\"ctl down\" data-bit=\"5\" aria-label=\"Down\"></button>\n"
"        <button class=\"ctl left\" data-bit=\"6\" aria-label=\"Left\"></button>\n"
"        <button class=\"ctl right\" data-bit=\"7\" aria-label=\"Right\"></button>\n"
"        <span class=\"hub\"></span>\n"
"      </div>\n"
"    </div>\n"
"  </div>\n"
"  <div class=\"center\">\n"
"    <div class=\"topbar\">\n"
"      <button class=\"ctl pill\" data-bit=\"2\" aria-label=\"Select\">SELECT</button>\n"
"      <button class=\"ctl pill\" data-bit=\"3\" aria-label=\"Start\">START</button>\n"
"    </div>\n"
"    <div class=\"screen\"><img id=\"v\" alt=\"PokeDaisy companion\" draggable=\"false\"></div>\n"
"    <div class=\"extras\">\n"
"      <button class=\"ctl extra\" data-action=\"ff\" aria-label=\"Fast forward\">FF</button>\n"
"      <button class=\"ctl extra\" data-action=\"menu\" aria-label=\"Quick menu\">MENU</button>\n"
"      <button class=\"ctl extra\" data-action=\"zoom\" aria-label=\"Zoom\">ZOOM</button>\n"
"    </div>\n"
"  </div>\n"
"  <div class=\"side right\" aria-label=\"Right controls\">\n"
"    <button class=\"ctl shoulder\" data-bit=\"11\" aria-label=\"R\">R</button>\n"
"    <div class=\"padwrap\">\n"
"      <div class=\"face\" aria-label=\"Face buttons\">\n"
"        <button class=\"ctl x\" data-bit=\"9\" aria-label=\"X\">X</button>\n"
"        <button class=\"ctl y\" data-bit=\"1\" aria-label=\"Y\">Y</button>\n"
"        <button class=\"ctl a\" data-bit=\"8\" aria-label=\"A\">A</button>\n"
"        <button class=\"ctl b\" data-bit=\"0\" aria-label=\"B\">B</button>\n"
"      </div>\n"
"    </div>\n"
"  </div>\n"
"</div>\n"
"<script>\n"
"// A home-screen app can restore the page a little scrolled, while fixed controls look unmoved;\n"
"// iOS then hit-tests them lower than they are drawn. Keep the page at zero and anchor the stage\n"
"// to the visual viewport, so drawing and touch always share one origin.\n"
"var stage=document.getElementById('stage');\n"
"function fixScroll(){try{window.scrollTo(0,0);}catch(_){ }document.documentElement.scrollTop=0;document.body.scrollTop=0;}\n"
"function fitStage(){var v=window.visualViewport;if(!v)return;stage.style.left=(v.pageLeft!==undefined?v.pageLeft:window.scrollX+v.offsetLeft)+'px';stage.style.top=(v.pageTop!==undefined?v.pageTop:window.scrollY+v.offsetTop)+'px';stage.style.width=v.width+'px';stage.style.height=v.height+'px';}\n"
"function fitView(){fixScroll();fitStage();}\n"
"fitView();\n"
"addEventListener('load',fitView);addEventListener('pageshow',function(){leaving=false;fitView();});addEventListener('resize',fitView);addEventListener('scroll',fitStage,{passive:true});\n"
"addEventListener('orientationchange',function(){setTimeout(fitView,150);});\n"
"document.addEventListener('visibilitychange',function(){if(!document.hidden)fitView();});\n"
"if(window.visualViewport){visualViewport.addEventListener('resize',fitView);visualViewport.addEventListener('scroll',fitStage);}\n"
"setTimeout(fitView,250);\n"
"var img=document.getElementById('v'),surface=document.querySelector('.screen'),busy=false;\n"
"function grab(){if(busy)return;busy=true;img.src='frame.bmp?t='+Date.now();}\n"
"img.onload=function(){busy=false;setTimeout(grab,60);};\n"
"img.onerror=function(){busy=false;setTimeout(grab,1000);};\n"
"grab();\n"
"var tapHeld=false,tapLast=0;\n"
"function at(e){var r=img.getBoundingClientRect(),nw=img.naturalWidth||341,nh=img.naturalHeight||256,s=Math.min(r.width/nw,r.height/nh),w=nw*s,h=nh*s,x=(e.clientX-(r.left+(r.width-w)/2))/w,y=(e.clientY-(r.top+(r.height-h)/2))/h;return [Math.max(0,Math.min(0.9999,x)),Math.max(0,Math.min(0.9999,y)),x>=0&&x<=1&&y>=0&&y<=1];}\n"
"// One at a time, in order: a press and its release sent together can arrive the other way round, and the tap is lost.\n"
"// One that hangs holds the rest up for a second at most, and a page on its way out doesn't wait.\n"
"var queue=Promise.resolve(),waiting=0,leaving=false;\n"
"function post(u){function go(){return fetch(u,{method:'POST',cache:'no-store',keepalive:true}).catch(function(){});}if(leaving){go();return;}waiting++;queue=queue.then(function(){return Promise.race([go(),new Promise(function(r){setTimeout(r,1000);})]);}).then(function(){waiting--;});}\n"
"function tap(x,y,d){post('tap?x='+x.toFixed(4)+'&y='+y.toFixed(4)+'&d='+(d?1:0));}\n"
"// The touch surface is the screen box, not the <img>: the image is swapped about 30 times a second, and a pointer\n"
"// capture on a replaced image can be lost mid-drag (the tab bar then never sees the tap).\n"
"surface.addEventListener('pointerdown',function(e){if(e.pointerType==='mouse'&&e.button!==0)return;var p=at(e);if(!p[2])return;e.preventDefault();tapHeld=true;tapLast=Date.now();if(surface.setPointerCapture)try{surface.setPointerCapture(e.pointerId);}catch(_){ }tap(p[0],p[1],1);});\n"
"surface.addEventListener('pointermove',function(e){if(!tapHeld)return;e.preventDefault();var n=Date.now();if(n-tapLast<40||waiting>1)return;tapLast=n;var p=at(e);if(p[2])tap(p[0],p[1],1);});\n"
"function tapUp(e){if(!tapHeld)return;tapHeld=false;var p=at(e);tap(p[0],p[1],0);}\n"
"surface.addEventListener('pointerup',tapUp);surface.addEventListener('pointercancel',tapUp);\n"
"// A pointer iOS cancels outside the screen must still let the press go.\n"
"window.addEventListener('pointerup',tapUp,true);window.addEventListener('pointercancel',tapUp,true);\n"
"var pads=[].slice.call(document.querySelectorAll('button[data-bit]')),acts=[].slice.call(document.querySelectorAll('button[data-action]')),held=Object.create(null),sent=-1,ffOn=false,ffAt=0;\n"
"var ffBtn=document.querySelector('[data-action=ff]');\n"
"function mask(){var m=0,k;for(k in held)m|=1<<held[k];return m;}\n"
"function paint(){var m=mask();pads.forEach(function(b){b.classList.toggle('on',!!(m&(1<<(+b.dataset.bit))));});}\n"
"function send(){var m=mask();if(m===sent)return;sent=m;post('input?b='+m);}\n"
"function setFf(v,fromPoll){if(fromPoll&&Date.now()-ffAt<1500)return;ffOn=!!v;if(ffBtn)ffBtn.classList.toggle('on',ffOn);}\n"
"function flash(b){b.classList.add('on');setTimeout(function(){if(b!==ffBtn||!ffOn)b.classList.remove('on');},140);}\n"
"function action(name,b){if(name==='ff'){setFf(!ffOn);ffAt=Date.now();post('action?a=ff&on='+(ffOn?1:0));return;}flash(b);post('action?a='+name);}\n"
"function down(e){if(e.pointerType==='mouse'&&e.button!==0)return;e.preventDefault();held[e.pointerId]=+this.dataset.bit;if(this.setPointerCapture)try{this.setPointerCapture(e.pointerId);}catch(_){ }paint();send();}\n"
"function up(e){if(e.pointerId in held){delete held[e.pointerId];paint();send();}}\n"
"pads.forEach(function(b){b.addEventListener('pointerdown',down);b.addEventListener('pointerup',up);b.addEventListener('pointercancel',up);b.addEventListener('lostpointercapture',up);b.addEventListener('contextmenu',function(e){e.preventDefault();});});\n"
"acts.forEach(function(b){b.addEventListener('pointerdown',function(e){if(e.pointerType==='mouse'&&e.button!==0)return;e.preventDefault();if(b.setPointerCapture)try{b.setPointerCapture(e.pointerId);}catch(_){ }action(b.dataset.action,b);});b.addEventListener('contextmenu',function(e){e.preventDefault();});});\n"
"// A pointer that iOS cancels outside the button must still let go, or the button stays held.\n"
"window.addEventListener('pointerup',up,true);window.addEventListener('pointercancel',up,true);\n"
"document.addEventListener('selectstart',function(e){e.preventDefault();});\n"
"document.addEventListener('dragstart',function(e){e.preventDefault();});\n"
"document.addEventListener('contextmenu',function(e){e.preventDefault();});\n"
"function release(){held=Object.create(null);paint();send();if(tapHeld){tapHeld=false;post('tap?d=0');}}\n"
"window.addEventListener('blur',release);\n"
"window.addEventListener('pagehide',function(){leaving=true;sent=-1;release();if(ffOn){ffOn=false;post('action?a=ff&on=0');}});\n"
"document.addEventListener('visibilitychange',function(){if(document.hidden)release();});\n"
"setInterval(function(){if(mask()){sent=-1;send();}},1200);\n"
"var ds=false;\n"
"function poll(){fetch('status',{cache:'no-store'}).then(function(r){return r.text();}).then(function(t){var l=t.split(String.fromCharCode(10)),on=false,ff=false;for(var i=0;i<l.length;i++){if(l[i].indexOf('ds ')==0)on=l[i].substring(3).trim()==='1';else if(l[i].indexOf('ff ')==0)ff=l[i].substring(3).trim()==='1';}if(on!==ds){ds=on;document.body.classList.toggle('ds',ds);}setFf(ff,true);}).catch(function(){});}\n"
"poll();setInterval(poll,2000);\n"
"send();\n"
"</script>\n"
"</body></html>\n";

/* ---- sockets ------------------------------------------------------------------------------------------------ */

static void send_all(pd_sock c, const void *data, size_t len) {
  const char *p = data;
  size_t off = 0;
  while (off < len) {
    int flags = 0;
#ifdef MSG_NOSIGNAL
    flags = MSG_NOSIGNAL; // a browser that closed the tab must not raise SIGPIPE and end the game
#endif
    int n = send(c, p + off, (int)(len - off), flags);
    if (n <= 0)
      return;
    off += (size_t)n;
  }
}

static void reply(pd_sock c, int code, const char *type, const void *body, size_t len) {
  const char *why = code == 200 ? "OK" : code == 204 ? "No Content" : code == 400 ? "Bad Request" : code == 404 ? "Not Found"
                    : code == 405 ? "Method Not Allowed" : "Service Unavailable";
  char head[256];
  int n = snprintf(head, sizeof head,
                   "HTTP/1.1 %d %s\r\nContent-Type: %s\r\nContent-Length: %zu\r\nCache-Control: no-store\r\n"
                   "Connection: close\r\n\r\n",
                   code, why, type, len);
  if (n > 0)
    send_all(c, head, (size_t)n);
  if (body && len)
    send_all(c, body, len);
}

/* A copy of the latest frame, or NULL when no game has drawn one yet. */
static unsigned char *frame_copy(int *w, int *h, size_t *pitch, int *format) {
  unsigned char *out = NULL;
  SDL_LockMutex(web_lock());
  if (frameHave && frame && frameW > 0 && frameH > 0 && framePitch > 0) {
    size_t bytes = (size_t)framePitch * (size_t)frameH;
    out = malloc(bytes);
    if (out) {
      memcpy(out, frame, bytes);
      *w = frameW;
      *h = frameH;
      *pitch = (size_t)framePitch;
      *format = frameFormat;
    }
  }
  SDL_UnlockMutex(lock);
  return out;
}

static void put32(unsigned char *p, uint32_t v) {
  p[0] = (unsigned char)(v & 255);
  p[1] = (unsigned char)((v >> 8) & 255);
  p[2] = (unsigned char)((v >> 16) & 255);
  p[3] = (unsigned char)((v >> 24) & 255);
}

/* A 24-bit BMP, bottom-up as BMP wants. */
static unsigned char *bmp_build(const unsigned char *src, int w, int h, size_t pitch, int format, size_t *size) {
  const size_t row = (size_t)w * 3;
  const size_t pad = (4 - (row & 3)) & 3;
  const size_t stride = row + pad;
  const size_t total = 54 + stride * (size_t)h;
  unsigned char *b = calloc(1, total);
  if (!b)
    return NULL;
  b[0] = 'B';
  b[1] = 'M';
  put32(b + 2, (uint32_t)total);
  put32(b + 10, 54);
  put32(b + 14, 40);
  put32(b + 18, (uint32_t)w);
  put32(b + 22, (uint32_t)h);
  b[26] = 1;  /* planes */
  b[28] = 24; /* bits a pixel */
  put32(b + 34, (uint32_t)(stride * (size_t)h));
  put32(b + 38, 2835); /* 72 dpi, the usual value */
  put32(b + 42, 2835);
  for (int y = 0; y < h; y++) {
    const unsigned char *line = src + (size_t)(h - 1 - y) * pitch;
    unsigned char *o = b + 54 + (size_t)y * stride;
    for (int x = 0; x < w; x++) {
      unsigned r, g, bl;
      if (format == 1) {
        uint32_t v = ((const uint32_t *)line)[x];
        r = (v >> 16) & 255;
        g = (v >> 8) & 255;
        bl = v & 255;
      } else {
        uint16_t v = ((const uint16_t *)line)[x];
        if (format == 2) {
          r = ((v >> 11) & 31) * 255 / 31;
          g = ((v >> 5) & 63) * 255 / 63;
          bl = (v & 31) * 255 / 31;
        } else {
          r = ((v >> 10) & 31) * 255 / 31;
          g = ((v >> 5) & 31) * 255 / 31;
          bl = (v & 31) * 255 / 31;
        }
      }
      o[x * 3] = (unsigned char)bl;
      o[x * 3 + 1] = (unsigned char)g;
      o[x * 3 + 2] = (unsigned char)r;
    }
  }
  *size = total;
  return b;
}

static bool query_value(const char *query, const char *key, char *out, size_t cap) {
  size_t k = strlen(key);
  const char *p = query;
  while (p && *p) {
    if (strlen(p) > k && !strncmp(p, key, k) && p[k] == '=') {
      const char *v = p + k + 1;
      const char *end = strchr(v, '&');
      size_t n = end ? (size_t)(end - v) : strlen(v);
      if (n >= cap)
        n = cap - 1;
      memcpy(out, v, n);
      out[n] = 0;
      return true;
    }
    p = strchr(p, '&');
    if (p)
      p++;
  }
  return false;
}

/* The request's Host names this server by an IPv4 address or localhost (with a port or not): a name might be another
 * site's, pointed here by DNS to reach the page from a browser. */
static bool host_ok(const char *req) {
  const char *h = NULL;
  for (const char *p = strstr(req, "\r\n"); p && p[2]; p = strstr(p + 2, "\r\n"))
    if (!strncasecmp(p + 2, "Host:", 5)) {
      h = p + 7;
      break;
    }
  if (!h)
    return false;
  while (*h == ' ' || *h == '\t')
    h++;
  size_t n = strcspn(h, ":\r\n");
  if (n == 9 && !strncasecmp(h, "localhost", 9))
    return true;
  int dots = 0;
  for (size_t i = 0; i < n; i++) {
    if (h[i] == '.')
      dots++;
    else if (h[i] < '0' || h[i] > '9')
      return false;
  }
  return n >= 7 && dots == 3;
}

/* A new code from the system's random numbers; false (the server stays off) when there are none to be had. */
static bool make_code(void) {
  unsigned char r[CODE_LEN];
#ifdef _WIN32
  for (int i = 0; i < CODE_LEN; i++) {
    unsigned v;
    if (rand_s(&v))
      return false;
    r[i] = (unsigned char)v;
  }
#else
  int fd = open("/dev/urandom", O_RDONLY);
  if (fd < 0)
    return false;
  ssize_t got = read(fd, r, sizeof r);
  close(fd);
  if (got != (ssize_t)sizeof r)
    return false;
#endif
  const size_t k = sizeof CODE_ALPHABET - 1;
  for (int i = 0; i < CODE_LEN; i++)
    code[i] = CODE_ALPHABET[r[i] % k]; // 256 % 31 leaves a slight lean to the first letters; 31^8 codes either way
  code[CODE_LEN] = 0;
  return true;
}

static void handle_request(pd_sock c) {
  /* A browser that opens the port and says nothing must not hold the thread (and the stop) forever. */
#ifdef _WIN32
  DWORD timeout = 2000;
  setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, (const char *)&timeout, sizeof timeout);
  setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, (const char *)&timeout, sizeof timeout);
#else
  struct timeval timeout = {2, 0};
  setsockopt(c, SOL_SOCKET, SO_RCVTIMEO, &timeout, sizeof timeout);
  setsockopt(c, SOL_SOCKET, SO_SNDTIMEO, &timeout, sizeof timeout);
#endif
  char req[2048];
  int n = recv(c, req, (int)sizeof req - 1, 0);
  if (n <= 0)
    return;
  req[n] = 0;
  char method[8], path[1024];
  if (sscanf(req, "%7s %1023s", method, path) != 2)
    return;
  static const char missing[] = "Not found\n";
  if (!host_ok(req)) {
    static const char bad[] = "Open the address PokeDaisy shows\n";
    reply(c, 400, "text/plain", bad, sizeof bad - 1);
    return;
  }
  const bool get = !strcmp(method, "GET"), post = !strcmp(method, "POST");
  if (!get && !post) {
    static const char denied[] = "GET or POST only\n";
    reply(c, 405, "text/plain", denied, sizeof denied - 1);
    return;
  }
  char *query = strchr(path, '?');
  if (query)
    *query++ = 0;
  // Every path is under the code: /<code>/, /<code>/frame.bmp, ... Anything else is a 404 that says nothing.
  if (path[0] != '/' || strncmp(path + 1, code, CODE_LEN) || (path[1 + CODE_LEN] && path[1 + CODE_LEN] != '/')) {
    reply(c, 404, "text/plain", missing, sizeof missing - 1);
    return;
  }
  if (!path[1 + CODE_LEN]) { // the address without its last slash: the page's relative paths need it
    char head[160];
    int hn = snprintf(head, sizeof head, "HTTP/1.1 301 Moved Permanently\r\nLocation: /%s/\r\nContent-Length: 0\r\n"
                                         "Connection: close\r\n\r\n", code);
    if (hn > 0)
      send_all(c, head, (size_t)hn);
    return;
  }
  memmove(path, path + 1 + CODE_LEN, strlen(path + 1 + CODE_LEN) + 1);
  // Whatever drives the game (a tap, the buttons, FF / MENU / ZOOM) is a POST, nothing else is: a prefetch or a page
  // from history can't press anything.
  const bool drives = !strcmp(path, "/tap") || !strcmp(path, "/input") || !strcmp(path, "/action");
  if (post != drives) {
    static const char denied[] = "Wrong method\n";
    reply(c, 405, "text/plain", denied, sizeof denied - 1);
    return;
  }
  SDL_LockMutex(web_lock());
  pageAt = SDL_GetTicks();
  SDL_UnlockMutex(lock);

  if (!strcmp(path, "/") || !strcmp(path, "/index.html")) {
    reply(c, 200, "text/html; charset=utf-8", PAGE, sizeof PAGE - 1);
    return;
  }
  if (!strcmp(path, "/frame.bmp")) {
    int w = 0, h = 0, format = 1;
    size_t pitch = 0, len = 0;
    unsigned char *src = frame_copy(&w, &h, &pitch, &format);
    if (!src) {
      static const char wait[] = "No frame yet\n";
      reply(c, 503, "text/plain", wait, sizeof wait - 1);
      return;
    }
    unsigned char *bmp = bmp_build(src, w, h, pitch, format, &len);
    free(src);
    if (!bmp) {
      static const char no[] = "Out of memory\n";
      reply(c, 503, "text/plain", no, sizeof no - 1);
      return;
    }
    reply(c, 200, "image/bmp", bmp, len);
    free(bmp);
    return;
  }
  if (!strcmp(path, "/tap")) {
    char buf[32];
    SDL_LockMutex(web_lock());
    double x = tapX, y = tapY;
    int d = tapDown ? 1 : 0;
    SDL_UnlockMutex(lock);
    if (query_value(query ? query : "", "x", buf, sizeof buf))
      x = atof(buf);
    if (query_value(query ? query : "", "y", buf, sizeof buf))
      y = atof(buf);
    if (query_value(query ? query : "", "d", buf, sizeof buf))
      d = atoi(buf) != 0;
    if (x != x) // a hand-made ?x=nan would make the cast below undefined
      x = 0.5;
    if (y != y)
      y = 0.5;
    if (x < 0)
      x = 0;
    if (x > 1)
      x = 1;
    if (y < 0)
      y = 0;
    if (y > 1)
      y = 1;
    SDL_LockMutex(web_lock());
    const bool wasDown = tapDown;
    tapX = x, tapY = y, tapAt = SDL_GetTicks();
    if (d) {
      if (!wasDown) {
        tapPulse = false;
        tapSawDown = false;
      }
      tapDown = true;
    } else {
      tapDown = false;
      if (wasDown && !tapSawDown)
        tapPulse = true; // a tap that began and ended between two frames must still run
      tapSawDown = false;
    }
    SDL_UnlockMutex(lock);
    reply(c, 204, "text/plain", NULL, 0);
    return;
  }
  if (!strcmp(path, "/input")) {
    char buf[32];
    unsigned bits = 0;
    if (query_value(query ? query : "", "b", buf, sizeof buf)) {
      long v = strtol(buf, NULL, 10);
      if (v > 0)
        bits = (unsigned)v & 0xFFF; // B, Y, SELECT, START, UP, DOWN, LEFT, RIGHT, A, X, L, R
    }
    uint32_t now = SDL_GetTicks();
    SDL_LockMutex(web_lock());
    unsigned added = bits & ~gameButtons;
    gameButtons = bits;
    gameAt = now;
    if (added) {
      gamePulse |= added;
      pulseAt = now;
    }
    SDL_UnlockMutex(lock);
    reply(c, 204, "text/plain", NULL, 0);
    return;
  }
  if (!strcmp(path, "/action")) {
    char what[16], buf[16];
    what[0] = 0;
    query_value(query ? query : "", "a", what, sizeof what);
    uint32_t now = SDL_GetTicks();
    SDL_LockMutex(web_lock());
    if (!strcmp(what, "ff")) {
      int on = gameFf;
      if (query_value(query ? query : "", "on", buf, sizeof buf))
        on = atoi(buf) != 0;
      else
        on = !gameFf;
      gameFf = on ? 1 : 0;
    } else if (!strcmp(what, "menu")) {
      gamePulse |= 1u << 14; // L3, the quick menu's button in the cores
      pulseAt = now;
    } else if (!strcmp(what, "zoom")) {
      gamePulse |= 1u << 15; // R3, the cores' ZOOM step
      pulseAt = now;
    }
    SDL_UnlockMutex(lock);
    reply(c, 204, "text/plain", NULL, 0);
    return;
  }
  if (!strcmp(path, "/status")) {
    char body[320];
    int w = 0, h = 0, format = 0;
    size_t pitch = 0;
    unsigned char *src = frame_copy(&w, &h, &pitch, &format);
    free(src);
    SDL_LockMutex(web_lock());
    int n = snprintf(body, sizeof body, "running %d\nframe %dx%d format %d\npointer %.3f %.3f down %d\nds %d\nbuttons %u\nff %d\nurl %s\n",
                     running, w, h, format, tapX, tapY, tapDown ? 1 : 0, gameDs, gameButtons, gameFf, url);
    SDL_UnlockMutex(lock);
    if (n > 0)
      reply(c, 200, "text/plain; charset=utf-8", body, (size_t)n);
    return;
  }
  reply(c, 404, "text/plain", missing, sizeof missing - 1);
}

static int web_thread(void *unused) {
  (void)unused;
  while (running) {
    fd_set set;
    FD_ZERO(&set);
    FD_SET(listener, &set);
    struct timeval wait = {0, 200000};
    int ready = select((int)listener + 1, &set, NULL, NULL, &wait);
    if (ready <= 0)
      continue;
    pd_sock c = accept(listener, NULL, NULL);
    if (c == PD_INVALID_SOCKET)
      continue;
    handle_request(c);
    pd_close_socket(c);
  }
  pd_close_socket(listener);
  listener = PD_INVALID_SOCKET;
  return 0;
}

/* ---- address ------------------------------------------------------------------------------------------------ */

/* A phone on the Wi-Fi can only reach a real LAN address: 127 and 169.254 (a link-local adapter or a tunnel) are
 * not it, and a VPN's 10.x is rarely the one the player means. Rank the usual home ranges above the rest. */
static int lan_score(const char *ip) {
  unsigned a = 0, b = 0;
  if (sscanf(ip, "%u.%u", &a, &b) != 2)
    return -1;
  if (a == 127 || (a == 169 && b == 254))
    return -1;
  if (a == 192 && b == 168)
    return 4;
  if (a == 10)
    return 2;
  if (a == 172 && b >= 16 && b <= 31)
    return 2;
  return 1;
}

/* The address this computer's own traffic leaves from: its Wi-Fi or cable, not a virtual machine's network. A UDP
 * socket's connect only picks the route, nothing is sent (192.0.2.1 is nobody's: the documentation range). */
static void route_address(char *out, size_t cap) {
  out[0] = 0;
  pd_sock s = socket(AF_INET, SOCK_DGRAM, 0);
  if (s == PD_INVALID_SOCKET)
    return;
  struct sockaddr_in to, me;
  memset(&to, 0, sizeof to);
  memset(&me, 0, sizeof me);
  to.sin_family = AF_INET;
  to.sin_port = htons(9);
  to.sin_addr.s_addr = htonl(0xC0000201u);
  socklen_t n = sizeof me;
  if (!connect(s, (struct sockaddr *)&to, sizeof to) && !getsockname(s, (struct sockaddr *)&me, &n) &&
      !inet_ntop(AF_INET, &me.sin_addr, out, (socklen_t)cap))
    out[0] = 0;
  pd_close_socket(s);
}
#ifndef _WIN32
/* A virtual machine's or a container's network: a phone can't reach it, so it's only taken with nothing else there. */
static bool virtual_network(const char *name) {
  static const char *const NAMES[] = {"bridge", "vmnet", "vboxnet", "docker", "br-", "virbr", "veth", "lxc"};
  for (size_t i = 0; i < sizeof NAMES / sizeof *NAMES; i++)
    if (!strncmp(name, NAMES[i], strlen(NAMES[i])))
      return true;
  return false;
}
#endif

static void lan_address(char *out, size_t cap) {
  out[0] = 0;
  int best = 0;
  char route[INET_ADDRSTRLEN];
  route_address(route, sizeof route);
#ifdef _WIN32
  char host[128];
  if (!gethostname(host, sizeof host)) {
    struct addrinfo hints, *res = NULL;
    memset(&hints, 0, sizeof hints);
    hints.ai_family = AF_INET;
    hints.ai_socktype = SOCK_STREAM;
    if (!getaddrinfo(host, NULL, &hints, &res)) {
      for (struct addrinfo *a = res; a; a = a->ai_next) {
        char ip[INET_ADDRSTRLEN] = "";
        const struct sockaddr_in *sin = (const struct sockaddr_in *)a->ai_addr;
        if (!inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof ip))
          continue;
        int score = lan_score(ip);
        // One step up, not past a home range: with a VPN on, the route is the VPN's.
        if (score > 0 && !strcmp(ip, route))
          score++;
        if (score > best) {
          snprintf(out, cap, "%s", ip);
          best = score;
        }
      }
      freeaddrinfo(res);
    }
  }
#else
  struct ifaddrs *ifs = NULL;
  if (!getifaddrs(&ifs)) {
    for (struct ifaddrs *i = ifs; i; i = i->ifa_next) {
      if (!i->ifa_addr || i->ifa_addr->sa_family != AF_INET)
        continue;
      if (!(i->ifa_flags & IFF_UP) || (i->ifa_flags & (IFF_LOOPBACK | IFF_POINTOPOINT))) // a VPN is point to point
        continue;
      char ip[INET_ADDRSTRLEN] = "";
      const struct sockaddr_in *sin = (const struct sockaddr_in *)i->ifa_addr;
      if (!inet_ntop(AF_INET, &sin->sin_addr, ip, sizeof ip))
        continue;
      int score = lan_score(ip);
      if (score > 0)
        score = virtual_network(i->ifa_name) ? 1 : score + (!strcmp(ip, route) ? 5 : 1);
      if (score > best) {
        snprintf(out, cap, "%s", ip);
        best = score;
      }
    }
    freeifaddrs(ifs);
  }
#endif
  if (!out[0])
    snprintf(out, cap, "127.0.0.1");
}

/* ---- public ------------------------------------------------------------------------------------------------- */

bool web_start(void) {
  if (running)
    return true;
  if (!web_lock())
    return false;
  const char *env = getenv("POCKET_WEB_PORT");
  int wanted = env ? atoi(env) : WEB_DEFAULT_PORT;
  port = wanted >= 1024 && wanted <= 65535 ? wanted : WEB_DEFAULT_PORT;
#ifdef _WIN32
  WSADATA wsa;
  if (WSAStartup(MAKEWORD(2, 2), &wsa))
    return false;
#endif
  char ip[INET_ADDRSTRLEN];
  lan_address(ip, sizeof ip);
  if (!make_code()) {
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  snprintf(address, sizeof address, "%s:%d/%s", ip, port, code);
  snprintf(url, sizeof url, "http://%s/", address);

  listener = socket(AF_INET, SOCK_STREAM, 0);
  if (listener == PD_INVALID_SOCKET) {
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  int one = 1;
  setsockopt(listener, SOL_SOCKET, SO_REUSEADDR, (const char *)&one, sizeof one);
  struct sockaddr_in at;
  memset(&at, 0, sizeof at);
  at.sin_family = AF_INET;
  at.sin_addr.s_addr = htonl(INADDR_ANY);
  at.sin_port = htons((unsigned short)port);
  if (bind(listener, (struct sockaddr *)&at, sizeof at) || listen(listener, 4)) {
    pd_close_socket(listener);
    listener = PD_INVALID_SOCKET;
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  running = 1;
  server = SDL_CreateThread(web_thread, "web", NULL);
  if (!server) {
    running = 0;
    pd_close_socket(listener);
    listener = PD_INVALID_SOCKET;
#ifdef _WIN32
    WSACleanup();
#endif
    return false;
  }
  fprintf(stderr, "Web companion: %s\n", url);
  return true;
}

void web_stop(void) {
  if (!running)
    return;
  running = 0;
  if (server) {
    SDL_WaitThread(server, NULL);
    server = NULL;
  }
  SDL_LockMutex(web_lock());
  gameButtons = gamePulse = 0;
  tapPulse = tapSawDown = false;
  gameFf = 0;
  SDL_UnlockMutex(lock);
#ifdef _WIN32
  WSACleanup();
#endif
  fprintf(stderr, "Web companion: stopped\n");
}

bool web_running(void) { return running != 0; }

const char *web_url(void) { return url; }

const char *web_address(void) { return address; }

void web_panel(const void *data, int w, int h) {
  if (!running || !data || w <= 0 || h <= 0)
    return;
  uint32_t now = SDL_GetTicks();
  size_t bytes = (size_t)w * (size_t)h * sizeof(uint32_t);
  SDL_LockMutex(web_lock());
  if (frameHave && w == frameW && h == frameH && now - frameAt < 33) {
    SDL_UnlockMutex(lock);
    return;
  }
  if (bytes > frameSize) {
    unsigned char *grown = realloc(frame, bytes);
    if (!grown) {
      SDL_UnlockMutex(lock);
      return;
    }
    frame = grown;
    frameSize = bytes;
  }
  memcpy(frame, data, bytes);
  frameW = w;
  frameH = h;
  framePitch = w * (int)sizeof(uint32_t);
  frameFormat = 1; // XRGB8888, the companion canvas's own format
  frameHave = true;
  frameAt = now;
  SDL_UnlockMutex(lock);
}

void web_touch(int *x, int *y, int *down) {
  SDL_LockMutex(web_lock());
  if (tapDown && SDL_GetTicks() - tapAt > 5000)
    tapDown = false; // the page went away mid-press
  if (tapDown)
    tapSawDown = true;
  const bool pulse = !tapDown && tapPulse;
  if (pulse) {
    tapPulse = false;
    tapSawDown = true;
  }
  // 65534, not 65535: the cores multiply by their width and divide by 65535, so the far edge must stay inside it.
  int fx = (int)(tapX * 65534.0 + 0.5), fy = (int)(tapY * 65534.0 + 0.5);
  *x = fx < 0 ? 0 : fx > 65534 ? 65534 : fx;
  *y = fy < 0 ? 0 : fy > 65534 ? 65534 : fy;
  *down = tapDown || pulse;
  SDL_UnlockMutex(lock);
}

unsigned web_game_buttons(void) {
  SDL_LockMutex(web_lock());
  uint32_t now = SDL_GetTicks();
  if (gameButtons && now - gameAt > 5000)
    gameButtons = 0; // the page went away while a button was held
  if (gamePulse && now - pulseAt > 50)
    gamePulse = 0;
  unsigned buttons = gameButtons | gamePulse;
  SDL_UnlockMutex(lock);
  return buttons;
}

void web_set_game(int ds) {
  SDL_LockMutex(web_lock());
  gameDs = ds ? 1 : 0;
  SDL_UnlockMutex(lock);
}

bool web_ff_on(void) {
  SDL_LockMutex(web_lock());
  if (gameFf && SDL_GetTicks() - pageAt > 10000)
    gameFf = 0; // the page went away: don't leave the game running fast
  bool on = gameFf != 0;
  SDL_UnlockMutex(lock);
  return on;
}

void web_clear_frame(void) {
  SDL_LockMutex(web_lock());
  frameHave = false;
  tapDown = false;
  tapPulse = tapSawDown = false;
  gameButtons = gamePulse = 0;
  gameDs = 0;
  gameFf = 0;
  SDL_UnlockMutex(lock);
}
