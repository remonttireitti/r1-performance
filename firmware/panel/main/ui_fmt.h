#pragma once
// Luku- ja aikamuotoilu suomalaisittain (desimaalipilkku; puuttuva arvo = "–"). Puhdas C, host-testattu.
#include <stddef.h>
#include <stdint.h>
void fmt_num(char *out, size_t n, float v, int decimals);      // "8,42" / "–"
void fmt_age(char *out, size_t n, uint32_t seconds);           // "12 s", "3 min", "2 h"
void fmt_uptime(char *out, size_t n, uint32_t seconds);        // "1 d 02:03:04" / "02:03:04"
