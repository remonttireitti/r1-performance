// Paneelin OTA-kehykset (main/ota_frame.c) Heltecin vastaanottajaa (heltec/src/ota_logic.h) vastaan: koko siirto + virheet
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <vector>
extern "C" {
#include "../main/ota_frame.h"
}
#include "../../heltec/src/ota_logic.h"
struct FakeFlash : OtaFlash {
    std::vector<uint8_t> data; bool began = false, fin = false;
    size_t maxSize() override { return 6553600; }
    bool begin(size_t) override { began = true; data.clear(); return true; }
    bool write(const uint8_t *d, size_t n) override { data.insert(data.end(), d, d + n); return true; }
    bool finish() override { fin = true; return true; }
    void abort() override { began = false; }
};
static int fails;
#define CHECK(c) do { if (!(c)) { fails++; printf("FAIL %d: %s\n", __LINE__, #c); } } while (0)
static std::string sha_hex(const std::vector<uint8_t> &v)
{
    R1Sha256 s; s.update(v.data(), v.size()); uint8_t d[32]; s.final(d); char h[65]; for (int i = 0; i < 32; i++) sprintf(h + 2 * i, "%02x", d[i]); return h;
}
int main()
{
    // CRC32 = zlib (kaikki testivektorit)
    CHECK(ota_crc32((const uint8_t *)"123456789", 9) == 0xCBF43926u);
    char b[16]; ota_b64((const uint8_t *)"foobar", 6, b); CHECK(!strcmp(b, "Zm9vYmFy")); ota_b64((const uint8_t *)"fo", 2, b); CHECK(!strcmp(b, "Zm8="));
    std::vector<uint8_t> img(20001); srand(1); for (auto &x : img) x = rand(); img[0] = 0xE9; img[12] = 9; img[13] = 0;   // ESP32-S3-otsikko
    FakeFlash fl; OtaSession ses(fl, 9);
    char rep[200], line[512]; uint32_t now = 1000;
    std::string sh = sha_hex(img);
    size_t bl = ota_frame_begin(line, sizeof(line), img.size(), sh.c_str(), 256); CHECK(bl > 0);
    int n = ses.handleLine(line, now, rep, sizeof(rep)); CHECK(n > 0 && strstr(rep, "\"ota_begin\",\"ok\":1")); printf("%s\n", rep);
    uint32_t frames = (img.size() + 255) / 256, next = 0; int retries = 0;
    while (next < frames) {
        size_t off = next * 256, len = std::min<size_t>(256, img.size() - off);
        size_t fl_ = ota_frame_data(line, sizeof(line), next, img.data() + off, len); CHECK(fl_ > 0 && fl_ < 511);
        // kehys 7: yksi rikkoutunut CRC; kehys 9: duplikaatti
        if (next == 7 && retries == 0) { char *p = strstr(line, "\"crc\":\"") + 7; p[0] = p[0] == '0' ? '1' : '0'; retries = 1; }
        n = ses.handleLine(line, now += 5, rep, sizeof(rep)); CHECK(n > 0);
        if (strstr(rep, "ota_nack")) { CHECK(strstr(rep, "\"err\":\"crc\"") != NULL); continue; }
        CHECK(strstr(rep, "ota_ack") != NULL);
        if (next == 9) { ses.handleLine(line, now += 5, rep, sizeof(rep)); CHECK(strstr(rep, "\"dup\":1") != NULL); }
        unsigned nx = 0; sscanf(strstr(rep, "\"next\":") + 7, "%u", &nx); next = nx;
    }
    n = ses.handleLine("{\"cmd\":\"ota_end\"}", now += 5, rep, sizeof(rep)); CHECK(n > 0 && strstr(rep, "\"ota_end\",\"ok\":1")); printf("%s\n", rep);
    CHECK(fl.fin && fl.data == img);
    // vaara sha -> vakava virhe, ei boot-osion vaihtoa
    FakeFlash f2; OtaSession s2(f2, 9);
    bl = ota_frame_begin(line, sizeof(line), img.size(), std::string(64, 'a').c_str(), 256); s2.handleLine(line, 0, rep, sizeof(rep));
    for (uint32_t k = 0; k < frames; k++) { size_t off = k * 256, len = std::min<size_t>(256, img.size() - off); ota_frame_data(line, sizeof(line), k, img.data() + off, len); s2.handleLine(line, 5, rep, sizeof(rep)); }
    n = s2.handleLine("{\"cmd\":\"ota_end\"}", 10, rep, sizeof(rep)); CHECK(strstr(rep, "sha256") && strstr(rep, "fatal") && !f2.fin);
    // vaara siru -> header-virhe
    FakeFlash f3; OtaSession s3(f3, 9); std::vector<uint8_t> bad = img; bad[0] = 0x00;
    ota_frame_begin(line, sizeof(line), bad.size(), sha_hex(bad).c_str(), 256); s3.handleLine(line, 0, rep, sizeof(rep));
    ota_frame_data(line, sizeof(line), 0, bad.data(), 256); s3.handleLine(line, 1, rep, sizeof(rep)); CHECK(strstr(rep, "header") && strstr(rep, "fatal"));
    printf("%s\n", fails ? "VIRHEITA" : "OTA-lahettaja OK");
    return fails;
}
