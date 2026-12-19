/* battery.c over a stand-in for /sys/class/power_supply: argv[1] is an empty folder to make it in. */
#include "battery.h"

#include <assert.h>
#include <stdio.h>
#include <string.h>
#include <sys/stat.h>

static char root[512];
static void put(const char *supply, const char *file, const char *text) {
  char path[1024];
  snprintf(path, sizeof path, "%s/%s", root, supply);
  mkdir(path, 0755);
  snprintf(path, sizeof path, "%s/%s/%s", root, supply, file);
  if (!text) {
    remove(path);
    return;
  }
  FILE *f = fopen(path, "w");
  assert(f);
  fprintf(f, "%s\n", text);
  fclose(f);
}

int main(int argc, char **argv) {
  assert(argc == 2);
  snprintf(root, sizeof root, "%s", argv[1]);
  int charging = 1;
  assert(pd_battery_read("/nowhere/at/all", &charging) == -1 && !charging);
  mkdir(root, 0755);
  put("usb", "type", "USB"); // a charger, and a controller's own battery: neither is the device's
  put("a-controller", "type", "Battery");
  put("a-controller", "scope", "Device");
  put("a-controller", "capacity", "12");
  put("rk817-battery", "type", NULL);
  put("BAT0", "type", NULL);
  assert(pd_battery_read(root, &charging) == -1);
  put("rk817-battery", "type", "Battery"); // a handheld's
  put("rk817-battery", "capacity", "83");
  put("rk817-battery", "status", "Charging");
  assert(pd_battery_read(root, &charging) == 83 && charging);
  put("rk817-battery", "status", "Not charging");
  assert(pd_battery_read(root, &charging) == 83 && !charging);
  put("BAT0", "type", "Battery"); // a laptop's: the first by name of two
  put("BAT0", "scope", "System");
  put("BAT0", "capacity", "104");
  put("BAT0", "status", "Discharging");
  assert(pd_battery_read(root, &charging) == 100 && !charging);
  put("BAT0", "capacity", "");
  assert(pd_battery_read(root, &charging) == 83);
  puts("battery: ok");
  return 0;
}
