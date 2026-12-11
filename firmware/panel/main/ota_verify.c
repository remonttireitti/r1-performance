// OTA:n puhtaat apufunktiot (host-testattu): versiovertailu ja URL-ratkaisu
#include "ota_panel.h"
#include <string.h>
#include <stdlib.h>
#include <stdio.h>

int otap_version_cmp(const char *a, const char *b)
{
    for (int i = 0; i < 4; i++) {
        long x = 0, y = 0;
        if (*a) { x = strtol(a, (char **)&a, 10); if (*a == '.') a++; else if (*a) { while (*a && *a != '.') a++; if (*a == '.') a++; } }
        if (*b) { y = strtol(b, (char **)&b, 10); if (*b == '.') b++; else if (*b) { while (*b && *b != '.') b++; if (*b == '.') b++; } }
        if (x != y) return x < y ? -1 : 1;
    }
    return 0;
}

int otap_resolve_url(const char *base, const char *ref, char *out, size_t n)
{
    if (!ref || !ref[0]) return -1;
    if (!strncmp(ref, "https://", 8)) { if (strlen(ref) >= n) return -1; strcpy(out, ref); return 0; }
    if (strncmp(base, "https://", 8)) return -1;
    if (!strncmp(ref, "http://", 7)) return -1;                 // vain TLS
    const char *host = base + 8, *slash = strchr(host, '/');
    size_t hl = slash ? (size_t)(slash - base) : strlen(base);   // https://host
    if (ref[0] == '/') { if (hl + strlen(ref) + 1 > n) return -1; snprintf(out, n, "%.*s%s", (int)hl, base, ref); return 0; }
    // suhteellinen polku: manifestin hakemisto
    const char *last = strrchr(base + 8, '/');
    size_t dl = last ? (size_t)(last - base) + 1 : hl;
    char tmp[300]; if (dl + strlen(ref) + 2 > sizeof(tmp)) return -1;
    snprintf(tmp, sizeof(tmp), "%.*s%s%s", (int)dl, base, last ? "" : "/", ref);
    if (strlen(tmp) >= n) return -1;
    strcpy(out, tmp); return 0;
}
