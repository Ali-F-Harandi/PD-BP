// Forced into every DSperate source the 3DS build compiles (dsperate.cmake): what devkitARM's newlib lacks or spells
// differently from glibc. C and C++ both (miniz and aes.c are C). Never a change to the submodule.
#pragma once

#include <fcntl.h>
#ifndef O_CLOEXEC
#define O_CLOEXEC 0
#endif

#ifdef __cplusplus
// devkitARM's uint32_t / int32_t are unsigned long / long (glibc's are unsigned int / int), so DSperate's
// std::min(u32, 0x100u) / std::max(s32, 0) have no single T: these take the two spellings of a 32-bit integer.
#include <algorithm>
namespace std {
constexpr unsigned long min(unsigned long a, unsigned int b) { return a < b ? a : b; }
constexpr unsigned long min(unsigned int a, unsigned long b) { return a < b ? a : b; }
constexpr unsigned long max(unsigned long a, unsigned int b) { return a > b ? a : b; }
constexpr unsigned long max(unsigned int a, unsigned long b) { return a > b ? a : b; }
constexpr long min(long a, int b) { return a < b ? a : b; }
constexpr long min(int a, long b) { return a < b ? a : b; }
constexpr long max(long a, int b) { return a > b ? a : b; }
constexpr long max(int a, long b) { return a > b ? a : b; }
constexpr long clamp(long v, int lo, int hi) { return v < lo ? lo : v > hi ? hi : v; }
}  // namespace std
#endif
