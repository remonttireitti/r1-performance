#!/usr/bin/env python3
"""Luo PC:n kyllästystaulukot CoolPropilla.

Höyrystyminen luetaan kastepisteestä (Q=1) ja lauhtuminen kupla- ja
kastepisteen keskiarvosta. R744 katkaistaan ennen kriittistä pistettä
(noin 31 °C): sen yläpuolella ei ole lauhtumislämpötilaa.

Aine, jota CoolProp ei tunne, merkitään puuttuvaksi. Lukuja ei keksitä.
"""
from __future__ import annotations

import math
from pathlib import Path

import CoolProp.CoolProp as CP

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "R1.Core" / "SaturationTables.cs"

# Koodi -> CoolProp-nimi. .MIX on CoolPropin valmis seos.
FLUIDS = {
    "R32": "R32",
    "R410A": "R410A",
    "R290": "R290",
    "R134a": "R134a",
    "R407C": "R407C",
    "R404A": "R404A",
    "R507A": "R507A",
    "R407A": "R407A.MIX",
    "R407F": "R407F.MIX",
    "R417A": "R417A.MIX",
    "R422D": "R422D.MIX",
    "R427A": "R427A.MIX",
    "R438A": "R438A.MIX",
    "R1234yf": "R1234yf",
    "R1234ze(E)": "R1234ze(E)",
    "R454B": "R454B.MIX",
    "R454C": "R454C.MIX",
    "R455A": "R455A.MIX",
    "R448A": "R448A.MIX",
    "R449A": "R449A.MIX",
    "R452A": "R452A.MIX",
    "R452B": "R452B.MIX",
    "R513A": "R513A.MIX",
    "R513B": "R513B",
    "R450A": "R450A.MIX",
    "R466A": "R466A.MIX",
    "R744": "R744",
    "R600a": "R600a",
    "R717": "R717",
    "R1270": "R1270",
    "R22": "R22",
}

STEP = 0.25  # bar


def curve(name: str):
    # Seoksilla Tcrit-kutsu epäonnistuu, vaikka kyllästys onnistuu.
    # Käyrä katkaistaan, kun CoolProp ei enää anna kyllästystä tai lämpötila
    # lähestyy kriittistä pistettä. R744:lle raja on 30,9 °C.
    co2 = name in {"R744", "CO2"}
    pressures, bubble, dew = [], [], []
    p = 0.8
    # R744:n kyllästys yltää noin 73 bariin ennen 31 °C:ta. Muilla 45 bar riittää.
    limit = 80.0 if co2 else 45.0
    while p <= limit + 1e-9:
        try:
            tb = CP.PropsSI("T", "P", p * 1e5, "Q", 0, name) - 273.15
            td = CP.PropsSI("T", "P", p * 1e5, "Q", 1, name) - 273.15
        except Exception:
            break
        if not (math.isfinite(tb) and math.isfinite(td)):
            break
        if co2 and (tb >= 30.9 or td >= 30.9):
            break
        if tb >= 95 or td >= 95:
            break
        pressures.append(p)
        bubble.append(tb)
        dew.append(td)
        p += STEP
    if len(pressures) < 4:
        raise RuntimeError(f"{name}: liian lyhyt käyrä")
    return pressures, bubble, dew


def fmt(values):
    return ", ".join(f"{v:.3f}" for v in values)


def main():
    tables = {}
    missing = []
    for code, name in FLUIDS.items():
        try:
            tables[code] = curve(name)
            print(f"{code} {name} {len(tables[code][0])} pistettä")
        except Exception as error:
            missing.append(code)
            print(f"{code} PUUTTUU {error}")
    lines = [
        "// Luotu windows/tools/generate-saturation-tables.py -skriptillä CoolPropista.",
        "// Älä muokkaa käsin. Höyrystyminen = kastepiste, lauhtuminen = kupla- ja kastepisteen keskiarvo.",
        "namespace R1.Core;",
        "public static class SaturationTables {",
        "    public static readonly string[] Missing = {" + ", ".join(f'"{c}"' for c in missing) + "};",
        "    public static bool Has(string? code) => Tables.ContainsKey(Refrigerants.Normalize(code));",
        "    /// <summary>Kyllästyslämpötila (°C) absoluuttipaineessa. condensing=true on lauhtuminen.</summary>",
        "    public static double? Celsius(string? code, double pBarAbs, bool condensing) {",
        "        if (!Tables.TryGetValue(Refrigerants.Normalize(code), out var table)) return null;",
        "        var p = table.P;",
        "        if (pBarAbs < p[0] || pBarAbs > p[^1]) return null;",
        "        var step = p[1] - p[0];",
        "        var at = (pBarAbs - p[0]) / step;",
        "        var index = Math.Min((int)at, p.Length - 2);",
        "        var frac = at - index;",
        "        double Lerp(double[] curve) => curve[index] + frac * (curve[index + 1] - curve[index]);",
        "        var bubble = Lerp(table.Bubble);",
        "        var dew = Lerp(table.Dew);",
        "        return condensing ? (bubble + dew) / 2.0 : dew;",
        "    }",
        "    private sealed record Curve(double[] P, double[] Bubble, double[] Dew);",
        "    private static readonly Dictionary<string, Curve> Tables = new() {",
    ]
    for code, (p, b, d) in tables.items():
        lines.append(f'        ["{code}"] = new(new[] {{ {fmt(p)} }}, new[] {{ {fmt(b)} }}, new[] {{ {fmt(d)} }}),')
    lines.append("    };")
    lines.append("}")
    OUT.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print("kirjoitettu", OUT, "puuttuu", missing)
    # Vertailupisteet testeille.
    for code, pabs in (("R410A", 10.0), ("R32", 5.42325), ("R744", 40.0)):
        if code not in tables:
            continue
        direct_dew = CP.PropsSI("T", "P", pabs * 1e5, "Q", 1, FLUIDS[code]) - 273.15
        direct_bub = CP.PropsSI("T", "P", pabs * 1e5, "Q", 0, FLUIDS[code]) - 273.15
        print(f"REF {code} {pabs} bar(a) dew {direct_dew:.4f} bubble {direct_bub:.4f} mid {(direct_dew+direct_bub)/2:.4f}")


if __name__ == "__main__":
    main()
