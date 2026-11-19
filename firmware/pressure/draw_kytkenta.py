#!/usr/bin/env python3
"""R1 ESP32: paine- ja PT1000-lämpöanturien kytkentäkuva."""

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt
from matplotlib.patches import FancyBboxPatch, Circle
from pathlib import Path

OUT = Path(__file__).with_name("esp32-paine-kytkenta.png")

fig, ax = plt.subplots(figsize=(20, 16))
ax.set_xlim(0, 200)
ax.set_ylim(0, 160)
ax.axis("off")

RED, BLK, BLU, GRN, ORG, PUR, YEL = (
    "#d62728",
    "#222222",
    "#1f77b4",
    "#2ca02c",
    "#ff7f0e",
    "#9467bd",
    "#c99a00",
)
TEAL = "#1a7a6d"
BRN = "#8c564b"


def box(x, y, w, h, t, c, fs=15):
    ax.add_patch(FancyBboxPatch((x, y), w, h, boxstyle="round,pad=0.6", fc=c, ec="black", lw=2))
    if t:
        ax.text(x + w / 2, y + h - 1.5, t, ha="center", va="top", fontsize=fs, weight="bold")


def pin(x, y, t, side):
    ax.plot(x, y, "o", color="black", ms=8)
    ax.text(
        x + (-1.5 if side == "r" else 1.5),
        y,
        t,
        ha="right" if side == "r" else "left",
        va="center",
        fontsize=11,
        weight="bold",
    )


def wire(pts, c, lw=4.5):
    xs, ys = zip(*pts)
    ax.plot(xs, ys, color=c, lw=lw, solid_capstyle="round", zorder=1)


def p5(x, y):
    ax.add_patch(Circle((x, y), 2.3, fc=RED, ec="black", zorder=3))
    ax.text(x, y, "+5V", ha="center", va="center", color="white", fontsize=8.5, weight="bold", zorder=4)


def v33(x, y):
    ax.add_patch(Circle((x, y), 2.3, fc=RED, ec="black", zorder=3))
    ax.text(x, y, "3V3", ha="center", va="center", color="white", fontsize=8, weight="bold", zorder=4)


def gnd(x, y):
    for i, w in enumerate([3, 2, 1]):
        ax.plot([x - w, x + w], [y - i * 0.9, y - i * 0.9], color=BLK, lw=3)
    ax.text(x, y - 4, "GND", ha="center", fontsize=9, weight="bold")


def divider(x, y, name):
    ax.add_patch(FancyBboxPatch((x, y - 4), 16, 8, boxstyle="round,pad=0.4", fc="#f5deb3", ec="black", lw=1.5))
    ax.text(x + 8, y + 1.6, name, ha="center", fontsize=10, weight="bold")
    ax.text(x + 8, y - 1.8, "10k + 20k", ha="center", fontsize=9)
    ax.plot(x - 0.4, y, "o", color="black", ms=7)
    ax.plot(x + 16.4, y, "o", color="black", ms=7)
    ax.plot(x + 8, y - 4.4, "o", color="black", ms=7)
    ax.text(x - 1, y + 1.8, "IN", fontsize=8, ha="right")
    ax.text(x + 17, y + 1.8, "OUT", fontsize=8)
    wire([(x + 8, y - 4.4), (x + 8, y - 7)], BLK)
    gnd(x + 8, y - 7)


# Title
ax.text(100, 157, "R1 paine- ja lämpömittaus – kytkentä", ha="center", fontsize=22, weight="bold")
ax.text(
    100,
    152.5,
    "Kaikki PUNAISET +5V-pallot = sama johto.   Kaikki 3V3-pallot = ESP32:n 3,3 V.   Kaikki MUSTAT GND-merkit = sama johto.",
    ha="center",
    fontsize=12,
    weight="bold",
    color="#444",
)

# ---------------------------------------------------------------------------
# Pressure sensors
# ---------------------------------------------------------------------------
for y, name, col, ain in [
    (136, "ANTURI 1\nMATALAPAINE", BLU, "A0"),
    (110, "ANTURI 2\nKORKEAPAINE", GRN, "A1"),
]:
    box(3, y - 8, 26, 20, "", "#e0f0ff", 13)
    ax.text(4.5, y + 2, name + "\nCarel SPKT", ha="left", va="center", fontsize=11.5, weight="bold")
    pin(29, y + 4, "+5V", "r")
    pin(29, y, "OUT", "r")
    pin(29, y - 4, "GND", "r")
    wire([(29, y + 4), (34, y + 4)], RED)
    p5(36.3, y + 4)
    wire([(29, y - 4), (34, y - 4), (34, y - 6)], BLK)
    gnd(34, y - 6)
    wire([(29, y), (50, y)], col)
    divider(50.4, y, "JAKAJA " + ("1" if ain == "A0" else "2"))
    wire([(66.8, y), (84, y)], col)

p5(36.3, 84)
wire([(38.6, 84), (50, 84)], ORG)
divider(50.4, 84, "JAKAJA 3")
wire([(66.8, 84), (84, 84)], ORG)
ax.text(8, 84, "5 V:n mittaus\n(ei anturia)", fontsize=12, weight="bold", va="center", color=ORG)

# ADS1015
box(84, 74, 24, 74, "ADS1015", "#e8ffe0")
for y, t, c in [(136, "A0", BLU), (110, "A1", GRN), (84, "A2", ORG)]:
    pin(84, y, t, "l")
    wire([(84, y), (84, y)], c)  # already wired to 84
pin(84, 77, "A3 (tyhjä)", "l")
for y, t in [(140, "VDD"), (132, "SCL"), (124, "SDA"), (116, "GND"), (108, "ADDR")]:
    pin(108, y, t, "r")

# ESP32
box(140, 78, 36, 70, "ESP32", "#fff3d0")
for y, t in [(140, "3V3"), (132, "GPIO22"), (124, "GPIO21"), (116, "GND")]:
    pin(140, y, t, "l")
# SPI / CS pins on the right and bottom of the ESP32 box
pin(176, 140, "5V / VIN", "r")
pin(176, 128, "GPIO18 CLK", "r")
pin(176, 120, "GPIO19 SDO", "r")
pin(176, 112, "GPIO23 SDI", "r")
pin(176, 102, "GPIO5 CS imu", "r")
pin(176, 96, "GPIO17 CS kuuma", "r")
pin(176, 90, "GPIO16 CS pais.", "r")
pin(176, 84, "GPIO4 CS neste", "r")

wire([(108, 140), (140, 140)], RED)
ax.text(124, 141.6, "3,3 V", ha="center", fontsize=11, color=RED, weight="bold")
wire([(108, 132), (140, 132)], YEL)
ax.text(124, 133.6, "SCL", ha="center", fontsize=10)
wire([(108, 124), (140, 124)], PUR)
ax.text(124, 125.6, "SDA", ha="center", fontsize=10)
wire([(108, 116), (140, 116)], BLK)
wire([(124, 116), (124, 110)], BLK)
gnd(124, 110)
wire([(108, 108), (112, 108), (112, 104)], BLK)
gnd(112, 104)
wire([(176, 140), (186, 140), (186, 148)], RED)
p5(186, 150.3)
ax.text(188, 143.5, "USB-virta\n(laturi)", ha="left", fontsize=10)

ax.text(
    126,
    74.8,
    "⚠ ÄLÄ vie 5 V:ia ADS1015:n VDD:hen!  VDD = 3,3 V",
    ha="center",
    fontsize=11,
    color=RED,
    weight="bold",
)

# ---------------------------------------------------------------------------
# PT1000 + MAX31865
# ---------------------------------------------------------------------------
ax.text(100, 66.6, "PT1000-lämpötilat — yhteinen SPI-väylä", ha="center", fontsize=15, weight="bold", color=TEAL)

temps = [
    (8, "IMUPUTKI", "GPIO5", BLU, 102),
    (54, "KUUMAKAASU", "GPIO17", ORG, 96),
    (100, "PAISUNTA-\nVENTTIILIN JÄLK.", "GPIO16", PUR, 90),
    (146, "NESTEPUTKI", "GPIO4", GRN, 84),
]

# Shared SPI backbone under the modules
bus_y = 14
# Vertical drop from ESP32 SPI pins to a right-side riser, then left along the bus
riser_x = 190
wire([(176, 128), (riser_x, 128), (riser_x, bus_y + 6)], YEL, lw=3.5)  # CLK
wire([(176, 120), (riser_x - 1.6, 120), (riser_x - 1.6, bus_y + 4)], TEAL, lw=3.5)  # SDO
wire([(176, 112), (riser_x - 3.2, 112), (riser_x - 3.2, bus_y + 2)], BRN, lw=3.5)  # SDI

# 3V3 rail for MAX modules: from ESP32 3V3 down the right, then left to each VIN.
wire([(176, 140), (196, 140), (196, 11.5), (8, 11.5)], RED, lw=3.2)

for x, name, cs, col, cs_pin_y in temps:
    # PT1000 sensor
    box(x, 52, 28, 13, "", "#e8f7f5")
    ax.text(x + 14, 61.5, "PT1000", ha="center", va="top", fontsize=11, weight="bold")
    ax.text(x + 14, 56.5, name, ha="center", va="center", fontsize=9, weight="bold")
    # two wires down to MAX31865
    mid = x + 14
    wire([(mid - 4, 52), (mid - 4, 48)], col, lw=3)
    wire([(mid + 4, 52), (mid + 4, 48)], BLK, lw=3)
    ax.text(mid - 5.5, 50, "F+", fontsize=7, ha="right", color=col)
    ax.text(mid + 5.5, 50, "F−", fontsize=7, ha="left")

    # MAX31865
    box(x, 24, 42, 24, "MAX31865", "#f3e8ff", 12)
    ax.text(x + 21, 41.5, cs, ha="center", fontsize=10, weight="bold", color=TEAL)
    ax.text(x + 21, 38.2, "VIN 3V3   GND", ha="center", fontsize=8)
    # RTD terminals
    pin(x + 10, 48, "", "l")
    pin(x + 18, 48, "", "l")
    wire([(mid - 4, 48), (x + 10, 48)], col, lw=3)
    wire([(mid + 4, 48), (x + 18, 48)], BLK, lw=3)

    # VIN / GND. VIN-pallo liittyy 3V3-kiskoon (y=11.5).
    v33(x + 8, 28)
    wire([(x + 8, 25.7), (x + 8, 11.5)], RED, lw=2.8)
    gnd(x + 34, 28)

    # CS up to ESP32 right pins: go right/left to riser then up
    cs_x = x + 21
    ax.plot(cs_x, 24, "o", color="black", ms=6)
    ax.text(cs_x, 22.2, "CS", ha="center", fontsize=8, weight="bold")
    wire([(cs_x, 24), (cs_x, 18), (riser_x + 1.6, 18), (riser_x + 1.6, cs_pin_y), (176, cs_pin_y)], col, lw=2.8)

    # SPI drops from each module to the shared bus
    ax.plot(x + 8, 24, "o", color="black", ms=5)
    ax.plot(x + 16, 24, "o", color="black", ms=5)
    ax.plot(x + 24, 24, "o", color="black", ms=5)
    wire([(x + 8, 24), (x + 8, bus_y + 6)], YEL, lw=2.8)
    wire([(x + 16, 24), (x + 16, bus_y + 4)], TEAL, lw=2.8)
    wire([(x + 24, 24), (x + 24, bus_y + 2)], BRN, lw=2.8)

# Horizontal SPI bus
wire([(8, bus_y + 6), (riser_x, bus_y + 6)], YEL, lw=3.5)
wire([(16, bus_y + 4), (riser_x - 1.6, bus_y + 4)], TEAL, lw=3.5)
wire([(24, bus_y + 2), (riser_x - 3.2, bus_y + 2)], BRN, lw=3.5)
ax.text(4, bus_y + 6, "CLK", ha="right", va="center", fontsize=9, weight="bold", color=YEL)
ax.text(4, bus_y + 4, "SDO", ha="right", va="center", fontsize=9, weight="bold", color=TEAL)
ax.text(4, bus_y + 2, "SDI", ha="right", va="center", fontsize=9, weight="bold", color=BRN)

# Notes
ax.add_patch(FancyBboxPatch((3, 1), 88, 10, boxstyle="round,pad=0.5", fc="#fffaf0", ec="#999", lw=1.5))
ax.text(5, 9.5, "Näin teet JAKAJAN (3 kpl):", fontsize=11, weight="bold", va="top")
ax.text(
    5,
    7.0,
    "IN ──[ 10 kΩ ]──●──[ 20 kΩ ]── GND\n                │\n               OUT → ADS",
    fontsize=10,
    family="monospace",
    va="top",
)

ax.add_patch(FancyBboxPatch((94, 1), 103, 10, boxstyle="round,pad=0.5", fc="#f3e8ff", ec="#999", lw=1.5))
ax.text(
    145.5,
    8.6,
    "PT1000-versio (Rref 4300 Ω), juotossillat 2-johtimiselle",
    ha="center",
    fontsize=12,
    weight="bold",
    va="center",
)
ax.text(
    145.5,
    4.4,
    "Neljä MAX31865-moduulia, yhteinen SPI (CLK GPIO18, SDO GPIO19, SDI GPIO23).\n"
    "CS-johdot ovat erilliset. 2-johtiminen PT1000: pidä johdot kohtuullisen lyhyinä.",
    ha="center",
    fontsize=10,
    va="center",
)

plt.savefig(OUT, dpi=110, bbox_inches="tight", facecolor="white")
print(f"wrote {OUT}")
