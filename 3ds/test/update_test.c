// The update parts every C build shares (pd_update.h): version order, the site's list, a release's signed list of files.
#include "pd_update.h"
#include "update_test_keys.h"

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static int failed;
#define CHECK(x) do { if (!(x)) printf("update_test: line %d: %s\n", __LINE__, #x), failed = 1; } while (0)

static void bytes(const char* hex, uint8_t* out) {
    for (; *hex; hex += 2) {
        char b[3] = { hex[0], hex[1], 0 };
        *out++ = (uint8_t) strtol(b, NULL, 16);
    }
}

// Lowest to highest, as AppUpdater.compareVersions orders them.
static void versions(void) {
    static const char* const V[] = { "0.9", "1.0.0-beta.1", "1.0.0-beta.2", "1.0.0-beta.10", "1.0.0-rc.1", "1.0.0", "1.0.0.4", "1.0.1", "1.7.10", "2" };
    const int n = sizeof V / sizeof *V;
    for (int i = 0; i < n; i++)
        for (int j = 0; j < n; j++) {
            const int d = pd_version_compare(V[i], V[j]);
            CHECK((d > 0) - (d < 0) == (i > j) - (i < j));
        }
    CHECK(pd_version_compare("v1.0", "1.0.0+77") == 0);
    CHECK(pd_version_compare("1.0-beta", "1.0-beta.1") < 0);
}

static void picking(void) {
    static const char LIST[] = "# newest files\n"
        "stable windows 1.7.2.4 34013956 PokeDaisy-1.7.2.4-windows-x86_64.zip\r\n"
        "beta windows 1.7.3-beta.2 36731035 PokeDaisy-1.7.3-beta.2-windows-x86_64.zip\n"
        "stable linux-x86_64 1.7.2 52 pokedaisy-linux-x86_64.zip\n"
        "stable linux-x86_64 9.0 52 ../../evil.zip\n"
        "stable linux-x86_64 9.0/.. 52 x.zip\n"
        "stable linux-x86_64 9.0 0 x.zip\n"
        "later linux-x86_64 9.0 52 x.zip\n"
        "stable linux-x86_64 9.0";
    struct pd_update u;
    CHECK(pd_update_pick(LIST, "windows", "1.7.2", false, &u) && !strcmp(u.version, "1.7.2.4") && u.size == 34013956 && !u.sha256[0]);
    CHECK(pd_update_pick(LIST, "windows", "1.7.2", true, &u) && !strcmp(u.file, "PokeDaisy-1.7.3-beta.2-windows-x86_64.zip"));
    CHECK(!pd_update_pick(LIST, "windows", "1.7.3-beta.2", true, &u));
    CHECK(!pd_update_pick(LIST, "windows", "1.7.3-beta.1", false, &u)); // a beta isn't taken back to the last release
    CHECK(pd_update_pick(LIST, "linux-x86_64", "1.7.1", true, &u) && !strcmp(u.version, "1.7.2"));
    CHECK(!pd_update_pick(LIST, "macos", "1.0", true, &u));
    CHECK(!pd_update_pick("<!doctype html><title>404</title>", "windows", "1.0", true, &u));
    CHECK(!pd_update_pick("", "windows", "1.0", true, &u));
}

// Signed by scripts/sign_update.py with update_test_keys.h's key.
static const char SIGNED[] = "pokedaisy-update 1\nversion 1.7.3-beta.2\n"
    "file bb4f3d3a7f10d26e14dd33b84b6db2041ab6f92ec83db1613128a19530ab4160 11 PokeDaisy-1.7.3-beta.2-windows-x86_64.zip\n"
    "file d205b03baa441650c4b297e8a77788467d3f559f7272d6950a917bdd4545788f 14 pokedaisy-linux-x86_64.zip\n";
static const char SIG[] = "ed25519 70b60b442e2674ec739ee5be9949ef87addefbdfdc21c2994bd86c1f4b8b9275abd6ee4c63ff6340c0391d20524e1e43a7344525ee989543ef379a1c2996fa0f\n";

static struct pd_update offer(const char* version, const char* file) {
    struct pd_update u = { .size = 999 };
    snprintf(u.version, sizeof u.version, "%s", version);
    snprintf(u.file, sizeof u.file, "%s", file);
    return u;
}
static void signatures(void) {
    const size_t n = sizeof SIGNED - 1;
    struct pd_update u = offer("1.7.3-beta.2", "pokedaisy-linux-x86_64.zip");
    CHECK(pd_update_can_install());
    CHECK(pd_update_signed_file(SIGNED, n, SIG, &u) && u.size == 14 && !strncmp(u.sha256, "d205b03b", 8));
    u = offer("1.7.3-beta.2", "pokedaisy.cia"); // not in it
    CHECK(!pd_update_signed_file(SIGNED, n, SIG, &u) && !u.sha256[0]);
    u = offer("1.7.3", "pokedaisy-linux-x86_64.zip"); // an older release's list under a newer one's address
    CHECK(!pd_update_signed_file(SIGNED, n, SIG, &u) && !u.sha256[0]);
    u = offer("1.7.3-beta.2", "pokedaisy-linux-x86_64.zip");
    char text[sizeof SIGNED], sig[sizeof SIG];
    for (size_t i = 0; i < n; i += 7) { // any byte changed
        memcpy(text, SIGNED, sizeof text);
        text[i] ^= 1;
        CHECK(!pd_update_signed_file(text, n, SIG, &u));
    }
    CHECK(!pd_update_signed_file(SIGNED, n - 1, SIG, &u));
    for (size_t i = 8; i < 136; i += 5) {
        memcpy(sig, SIG, sizeof sig);
        sig[i] = sig[i] == '0' ? '1' : '0';
        CHECK(!pd_update_signed_file(SIGNED, n, sig, &u));
    }
    CHECK(!pd_update_signed_file(SIGNED, n, "", &u) && !pd_update_signed_file(SIGNED, n, "ed25519 70b6", &u));
    snprintf(text, sizeof text, "%s", SIG);
    text[strlen(text) - 1] = 'x';
    CHECK(!pd_update_signed_file(SIGNED, n, text, &u));
    CHECK(!u.sha256[0] && u.size == 999);
}

// RFC 8032's vectors, and the second signature TweetNaCl would take (S + L).
static void ed25519(void) {
    uint8_t key[32], sig[64], order[32];
    bytes("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a", key);
    bytes("e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b", sig);
    CHECK(pd_ed25519_verify(sig, (const uint8_t*) "", 0, key));
    bytes("3d4017c3e843895a92b70aa74d1b7ebc9c982ccf2ec4968cc0cd55f12af4660c", key);
    bytes("92a009a9f0d4cab8720e820b5f642540a2b27b5416503f8fb3762223ebdb69da085ac1e43e15996e458f3613d0f11d8c387b2eaeb4302aeeb00d291612bb0c00", sig);
    CHECK(pd_ed25519_verify(sig, (const uint8_t*) "\x72", 1, key));
    CHECK(!pd_ed25519_verify(sig, (const uint8_t*) "\x73", 1, key));
    bytes("edd3f55c1a631258d69cf7a2def9de1400000000000000000000000000000010", order);
    for (int i = 0, carry = 0; i < 32; i++) {
        carry += sig[32 + i] + order[i];
        sig[32 + i] = (uint8_t) carry;
        carry >>= 8;
    }
    CHECK(!pd_ed25519_verify(sig, (const uint8_t*) "\x72", 1, key));
}

// 48 bytes: with the 64 hashed before them the length needs a block of its own, which RFC 8032's short vectors never reach.
static void long_padding(void) {
    uint8_t sig[64];
    bytes("65663f607512281b601fe8f6654131691ecdaff727125a132cba9aa2c83680d59fa607f6d61d2b1822f2c93b5702de5a398ef5542cf052a5e296736fc1d6a20d", sig);
    CHECK(pd_ed25519_verify(sig, (const uint8_t*) "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx", 48, PD_UPDATE_KEYS[0]));
}

static void sha256(void) {
    struct pd_sha256 s;
    char out[65];
    pd_sha256_start(&s);
    pd_sha256_hex(&s, out);
    CHECK(!strcmp(out, "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"));
    pd_sha256_start(&s);
    for (int i = 0; i < 1000000;) { // a million a's, in uneven pieces
        static const char A[] = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        int n = 1 + i % 97;
        n = n < 1000000 - i ? n : 1000000 - i;
        pd_sha256_add(&s, A, (size_t) n);
        i += n;
    }
    pd_sha256_hex(&s, out);
    CHECK(!strcmp(out, "cdc76e5c9914fb9281a1c7e284d73e67f1809a48a497200e046d39ccc7112cd0"));
}

int main(void) {
    versions();
    picking();
    signatures();
    ed25519();
    long_padding();
    sha256();
    puts(failed ? "update_test: FAILED" : "update_test: ok");
    return failed;
}
