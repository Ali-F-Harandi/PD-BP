// GPL-3.0. Reading a DS cart's own files (map_art.cpp's readers): each throws std::runtime_error when what it reads isn't there.
#pragma once
#include <cstdint>
#include <string>
#include <vector>
namespace ds_cart {
std::vector<uint8_t> file(const std::vector<uint8_t>& rom,const std::string& path);
std::vector<uint8_t> member(const std::vector<uint8_t>& narc,unsigned id);
unsigned members(const std::vector<uint8_t>& narc);
// A Gen 5 message bank's lines, [last] the last one wanted.
std::vector<std::string> gen5_text(const std::vector<uint8_t>& bank,int last);
}
