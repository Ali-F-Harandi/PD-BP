// GPL-3.0. The 3DS companion's cart reader and RAM reader on the player's own files, off Azahar:
//   n3ds-test <cart> [<folder for the pictures>]
#include "cart.h"
#include <cstdio>
#include <cstring>
#include <string>

static void ppm(const std::string& path, const std::vector<uint32_t>& argb, int w, int h)
{
    if (FILE* f = std::fopen(path.c_str(), "wb")) {
        std::fprintf(f, "P6 %d %d 255\n", w, h);
        for (uint32_t p : argb) {
            if (!(p >> 24)) p = 0x606060;
            const uint8_t c[3] = {uint8_t(p >> 16), uint8_t(p >> 8), uint8_t(p)};
            std::fwrite(c, 1, 3, f);
        }
        std::fclose(f);
    }
}

int main(int argc, char** argv)
{
    N3dsCart cart;
    if (argc < 2 || !cart.open(argv[1])) { std::puts("not a cart the companion knows"); return 1; }
    std::printf("title %016llx species %s %s move %s item %s ability %s\n", (unsigned long long) cart.titleId, cart.species(1), cart.species(25),
                cart.move(33), cart.item(17), cart.ability(65));
    const N3dsPersonal* r = cart.personal(1);
    std::printf("#1 %s/%s stats %d %d %d %d %d %d growth %d; %s power %d pp %d\n", n3ds_type_names[r->type1], n3ds_type_names[r->type2], r->stats[0],
                r->stats[1], r->stats[2], r->stats[3], r->stats[4], r->stats[5], r->growth, cart.move(85), cart.move_data(85)->power, cart.move_data(85)->pp);
    std::printf("%s: %s | %s\n", cart.species(1), cart.category(1).c_str(), cart.dex_text(1).c_str());
    std::printf("%s: %s\n", cart.item(17), cart.item_description(17).c_str());
    for (const auto& e : cart.evolutions[size_t(133)]) std::printf("  -> %s: %s\n", cart.species(e.species), cart.how(e).c_str());
    size_t withWild = 0;
    int shown = 0;
    for (size_t z = 0; z < cart.wilds.size(); ++z) {
        if (cart.wilds[z].empty()) continue;
        ++withWild;
        if (shown++ < 3)
            for (const auto& t : cart.wilds[z]) {
                std::printf("zone %zu %s %s:", z, cart.place(int(z)), t.method);
                for (const auto& s : t.slots) std::printf(" %s %d-%d %d%%", cart.species(s.species), s.low, s.high, s.percent);
                std::puts("");
            }
    }
    std::printf("zones %zu, %zu with wild; map %dx%d, %zu spots, pin %dx%d; islands %d %d %d %d\n", cart.zonePlaces.size(), withWild, cart.mapPicture.w,
                cart.mapPicture.h, cart.spots.size(), cart.pin.w, cart.pin.h, cart.islands[0].w, cart.islands[1].w, cart.islands[2].w, cart.islands[3].w);
    std::printf("machines %zu: %s / %s\n", cart.machines.size(), cart.item(328), cart.item(420));
    for (const auto& b : cart.bosses_ahead(0)) {
        std::printf("boss %s:", b.name.c_str());
        for (const auto& m : b.team) std::printf(" %s %d", cart.species(m.species), m.level);
        std::puts("");
    }
    const auto icons = cart.species_icons(), items = cart.item_icons();
    size_t have = 0, haveItems = 0;
    for (const auto& i : icons) have += !i.empty();
    for (const auto& i : items) haveItems += !i.empty();
    std::printf("icons %zu of %zu, items %zu of %zu\n", have, icons.size(), haveItems, items.size());
    if (argc > 2) {
        const std::string dir = argv[2];
        const auto sheet = [&](const std::vector<std::vector<uint32_t>>& from, const char* name) {
            std::vector<uint32_t> all(size_t(32 * 32) * 32 * 26);
            for (size_t i = 0; i < from.size() && i < 32 * 26; ++i)
                if (from[i].size() == 1024)
                    for (size_t y = 0; y < 32; ++y) std::memcpy(&all[(i / 32 * 32 + y) * 1024 + i % 32 * 32], &from[i][y * 32], 128);
            ppm(dir + "/" + name, all, 1024, 32 * 26);
        };
        sheet(icons, "icons.ppm");
        sheet(items, "items.ppm");
        if (cart.mapPicture.w) ppm(dir + "/map.ppm", cart.mapPicture.argb, cart.mapPicture.w, cart.mapPicture.h);
        if (cart.pin.w) ppm(dir + "/pin.ppm", cart.pin.argb, cart.pin.w, cart.pin.h);
        for (size_t i = 0; i < 4; ++i) if (cart.islands[i].w) ppm(dir + "/island" + std::to_string(i + 1) + ".ppm", cart.islands[i].argb, cart.islands[i].w, cart.islands[i].h);
    }
    return 0;
}
