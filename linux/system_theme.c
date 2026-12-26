#include "system_theme.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#if defined(_WIN32) && !defined(PD_UWP)
#include <windows.h>

int pd_system_dark(void) {
  DWORD light = 1, size = sizeof light;
  if (RegGetValueA(HKEY_CURRENT_USER, "Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "AppsUseLightTheme",
                   RRF_RT_REG_DWORD, NULL, &light, &size) != ERROR_SUCCESS)
    return -1;
  return !light;
}
#elif defined(_WIN32) || defined(PD_SWITCH)
int pd_system_dark(void) { return -1; }
#else
/* What a command prints (its first line); false when it isn't there or says nothing. */
static int says(const char *command, char *out, int len) {
  FILE *p = popen(command, "r");
  out[0] = 0;
  if (!p)
    return 0;
  const int got = fgets(out, len, p) != NULL;
  pclose(p);
  return got;
}
int pd_system_dark(void) {
  char line[128];
#ifdef __APPLE__
  // Set to Dark only while it is: in light the key isn't there.
  return says("/usr/bin/defaults read -g AppleInterfaceStyle 2>/dev/null", line, sizeof line) && strstr(line, "Dark") != NULL;
#else
  // A desktop session only: a handheld's firmware has neither, nor a shell worth starting for it.
  if (!getenv("DBUS_SESSION_BUS_ADDRESS") || !(getenv("WAYLAND_DISPLAY") || getenv("DISPLAY")))
    return -1;
  // The desktops' shared answer (the portal: 1 prefers dark, 2 light, 0 neither), then GNOME's own.
  if (says("gdbus call --session --timeout 1 --dest org.freedesktop.portal.Desktop --object-path /org/freedesktop/portal/desktop "
           "--method org.freedesktop.portal.Settings.Read org.freedesktop.appearance color-scheme 2>/dev/null", line, sizeof line) &&
      strstr(line, "uint32"))
    return strstr(line, "uint32 1") != NULL;
  if (says("gsettings get org.gnome.desktop.interface color-scheme 2>/dev/null", line, sizeof line))
    return strstr(line, "dark") != NULL;
  return -1;
#endif
}
#endif
