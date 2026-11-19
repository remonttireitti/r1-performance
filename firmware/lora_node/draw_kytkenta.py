#!/usr/bin/env python3
"""R1 Heltec Wireless Stick Lite V3 -etäsolmun kytkentäkuva."""

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, Circle
from pathlib import Path

OUT = Path(__file__).with_name("heltec-wsl-v3-kytkenta.png")

fig, ax = plt.subplots(figsize=(16, 11))
ax.set_xlim(0, 160)
ax.set_ylim(0, 110)
ax.axis("off")

RED, BLK, BLU, GRN, YEL = "#d62728", "#222222", "#1f77b4", "#2ca02c", "#c99a00"
TEAL, BRN = "#1a7a6d", "#8c564b"


def box(x, y, w, h, t, c, fs=15):
    ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0.6", fc=c, ec="black", lw=2))
    if t:
        ax.text(x + w / 2, y + h - 1.5, t, ha="center", va="top", fontsize=fs, weight="bold")


def pin(x, y, t, side, fs=11):
    ax.plot(x, y, "o", color="black", ms=8)
    ax.text(
        x + (-1.5 if side == "r" else 1.5),
        y,
        t,
        ha="right" if side == "r" else "left",
        va="center",
        fontsize=fs,
        weight="bold",
    )


def wire(pts, c, lw=4.5):
    xs, ys = zip(*pts)
    ax.plot(xs, ys, color=c, lw=lw, solid_capstyle="round", zorder=1)


def v33(x, y):
    ax.add_patch(Circle((x, y), 2.3, fc=RED, ec="black", zorder=3))
    ax.text(x, y, "3V3", ha="center", va="center", color="white", fontsize=8, weight="bold", zorder=4)


def gnd(x, y):
    for i, w in enumerate([3, 2, 1]):
        ax.plot([x - w, x + w], [y - i * 0.9, y - i * 0.9], color=BLK, lw=3)
    ax.text(x, y - 4, "GND", ha="center", fontsize=9, weight="bold")


ax.text(80, 107, "R1 etäsolmu – Heltec Wireless Stick Lite V3", ha="center", fontsize=20, weight="bold")
ax.text(
    80,
    102.5,
    "Sama kytkentä lauhde- ja keruusolmulle.  Oletus: kaksi PT1000 (väliaine sisään / ulos).",
    ha="center",
    fontsize=12,
    weight="bold",
    color="#444",
)

box(112, 48, 42, 50, "Stick Lite V3", "#fff3d0", 15)
pin(112, 90, "3V3", "l")
pin(112, 80, "GPIO33 CLK", "l", 10)
pin(112, 72, "GPIO34 SDO", "l", 10)
pin(112, 64, "GPIO26 SDI", "l", 10)
pin(112, 56, "GND", "l")
pin(154, 90, "5V / USB", "r", 10)
pin(154, 76, "GPIO4 CS1", "r", 10)
pin(154, 68, "GPIO5 CS2", "r", 10)
ax.text(133, 51, "LoRa SX1262\n869,525 MHz", ha="center", fontsize=10, color=TEAL, weight="bold")

temps = [
    (6, "VÄLIAINE\nSISÄÄN", "GPIO4  CS1", BLU, 76, "ch1"),
    (56, "VÄLIAINE\nULOS", "GPIO5  CS2", GRN, 68, "ch2"),
]
bus_y = 14
wire([(112, 80), (4, 80), (4, bus_y + 8)], YEL, lw=3.5)
wire([(112, 72), (6, 72), (6, bus_y + 5)], TEAL, lw=3.5)
wire([(112, 64), (8, 64), (8, bus_y + 2)], BRN, lw=3.5)
wire([(112, 90), (108, 90), (108, 11.5), (2, 11.5)], RED, lw=3.2)

for x, name, cs, col, cs_y, ch in temps:
    box(x, 78, 32, 16, "", "#e8f7f5")
    ax.text(x + 16, 91.5, "PT1000", ha="center", va="top", fontsize=12, weight="bold")
    ax.text(x + 16, 84, name, ha="center", va="center", fontsize=11, weight="bold")
    mid = x + 16
    box(x, 28, 42, 32, "MAX31865", "#f3e8ff", 13)
    ax.text(x + 21, 52, cs, ha="center", fontsize=12, weight="bold", color=TEAL)
    ax.text(x + 21, 47, "VIN 3V3    GND", ha="center", fontsize=9)
    wire([(mid - 5, 78), (mid - 5, 60), (x + 12, 60)], col, lw=3)
    wire([(mid + 5, 78), (mid + 5, 60), (x + 22, 60)], BLK, lw=3)
    ax.plot(x + 12, 60, "o", color="black", ms=6)
    ax.plot(x + 22, 60, "o", color="black", ms=6)
    v33(x + 10, 33)
    wire([(x + 10, 30.7), (x + 10, 11.5)], RED, lw=2.8)
    gnd(x + 32, 33)
    csx = x + 21
    ax.plot(csx, 28, "o", color="black", ms=7)
    ax.text(csx, 25.8, "CS", ha="center", fontsize=8, weight="bold")
    wire([(csx, 28), (csx, 20), (160, 20), (160, cs_y), (154, cs_y)], col, lw=2.8)
    wire([(x + 10, 28), (x + 10, bus_y + 8)], YEL, lw=2.8)
    wire([(x + 18, 28), (x + 18, bus_y + 5)], TEAL, lw=2.8)
    wire([(x + 26, 28), (x + 26, bus_y + 2)], BRN, lw=2.8)
    ax.plot(x + 10, 28, "o", color="black", ms=5)
    ax.plot(x + 18, 28, "o", color="black", ms=5)
    ax.plot(x + 26, 28, "o", color="black", ms=5)

wire([(4, bus_y + 8), (100, bus_y + 8)], YEL, lw=3.5)
wire([(6, bus_y + 5), (100, bus_y + 5)], TEAL, lw=3.5)
wire([(8, bus_y + 2), (100, bus_y + 2)], BRN, lw=3.5)
ax.text(2, bus_y + 8, "CLK", ha="right", va="center", fontsize=9, weight="bold", color=YEL)
ax.text(2, bus_y + 5, "SDO", ha="right", va="center", fontsize=9, weight="bold", color=TEAL)
ax.text(2, bus_y + 2, "SDI", ha="right", va="center", fontsize=9, weight="bold", color=BRN)

ax.add_patch(FancyBboxPatch((102, 2), 56, 22, boxstyle="round,pad=0.5", fc="#f3e8ff", ec="#999", lw=1.5))
ax.text(130, 21.5, "PT1000-versio (Rref 4300 Ω),", ha="center", fontsize=10, weight="bold")
ax.text(130, 18.2, "juotossillat 2-johtimiselle", ha="center", fontsize=10, weight="bold")
ax.text(
    130,
    11.5,
    "Kaksi lisää voidaan lisätä:\nCS3 GPIO6, CS4 GPIO7.\nKäännös: -e lauhde tai -e keruu.",
    ha="center",
    va="center",
    fontsize=10,
)

plt.savefig(OUT, dpi=110, bbox_inches="tight", facecolor="white")
print(f"wrote {OUT}")
