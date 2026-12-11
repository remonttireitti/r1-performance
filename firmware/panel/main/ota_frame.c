#include "ota_frame.h"
#include <stdio.h>
#include <string.h>

uint32_t ota_crc32(const uint8_t *d, size_t n)
{
    static uint32_t tab[16]; static int init;
    if (!init) { for (uint32_t i = 0; i < 16; i++) { uint32_t c = i; for (int k = 0; k < 4; k++) c = (c & 1) ? (c >> 1) ^ 0xEDB88320u : c >> 1; tab[i] = c; } init = 1; }
    uint32_t c = 0xFFFFFFFFu;
    for (size_t i = 0; i < n; i++) { c ^= d[i]; c = (c >> 4) ^ tab[c & 15]; c = (c >> 4) ^ tab[c & 15]; }
    return c ^ 0xFFFFFFFFu;
}
size_t ota_b64(const uint8_t *d, size_t n, char *out)
{
    static const char A[] = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
    size_t o = 0;
    for (size_t i = 0; i < n; i += 3) {
        uint32_t v = (uint32_t)d[i] << 16 | (i + 1 < n ? (uint32_t)d[i + 1] << 8 : 0) | (i + 2 < n ? d[i + 2] : 0);
        out[o++] = A[v >> 18 & 63]; out[o++] = A[v >> 12 & 63];
        out[o++] = i + 1 < n ? A[v >> 6 & 63] : '='; out[o++] = i + 2 < n ? A[v & 63] : '=';
    }
    out[o] = 0;
    return o;
}
size_t ota_frame_data(char *out, size_t cap, uint32_t seq, const uint8_t *d, size_t n)
{
    if (cap < 64 + 4 * ((n + 2) / 3) + 1) return 0;
    int p = snprintf(out, cap, "{\"cmd\":\"ota_data\",\"seq\":%lu,\"crc\":\"%08lx\",\"d\":\"", (unsigned long)seq, (unsigned long)ota_crc32(d, n));
    p += (int)ota_b64(d, n, out + p);
    out[p++] = '"'; out[p++] = '}'; out[p] = 0;
    return (size_t)p;
}
size_t ota_frame_begin(char *out, size_t cap, uint32_t size, const char *sha_hex, uint32_t chunk)
{
    int n = snprintf(out, cap, "{\"cmd\":\"ota_begin\",\"size\":%lu,\"sha256\":\"%s\",\"chunk\":%lu}", (unsigned long)size, sha_hex, (unsigned long)chunk);
    return n > 0 && (size_t)n < cap ? (size_t)n : 0;
}
