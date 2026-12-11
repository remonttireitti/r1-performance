#include "ui_fmt.h"
#include <stdio.h>
#include <string.h>
#include <math.h>
#include <stdint.h>

void fmt_num(char *out, size_t n, float v, int dec)
{
    if (isnan(v) || isinf(v)) { snprintf(out, n, "–"); return; }
    if (dec < 0) dec = 0;
    if (dec > 3) dec = 3;
    snprintf(out, n, "%.*f", dec, (double)v);
    if (!strcmp(out, "-0") || !strcmp(out, "-0.0") || !strcmp(out, "-0.00") || !strcmp(out, "-0.000")) memmove(out, out + 1, strlen(out));   // ei "-0,0"
    for (char *p = out; *p; p++) if (*p == '.') *p = ',';
}
void fmt_age(char *out, size_t n, uint32_t s)
{
    if (s == UINT32_MAX) snprintf(out, n, "–");
    else if (s < 100) snprintf(out, n, "%u s", (unsigned)s);
    else if (s < 6000) snprintf(out, n, "%u min", (unsigned)(s / 60));
    else snprintf(out, n, "%u h", (unsigned)(s / 3600));
}
void fmt_uptime(char *out, size_t n, uint32_t s)
{
    unsigned d = s / 86400, h = (s / 3600) % 24, m = (s / 60) % 60, x = s % 60;
    if (d) snprintf(out, n, "%u d %02u:%02u:%02u", d, h, m, x);
    else snprintf(out, n, "%02u:%02u:%02u", h, m, x);
}
