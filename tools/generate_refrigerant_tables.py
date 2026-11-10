"""
Generoi kylmäaineen kylläisyys- ja ylikuumen taulukot COP-laskentaan.

Lähde: CoolProp (NIST/Wagman-yhteistyö). Taulukot generoidaan kerran ja
tallennetaan JSON-muodossa, jotta sekä Android-sovellus että pilvipalvelu
käyttävät samoja lukuja (ei ajonaikaista CoolProp-riippuvuutta).

Käyttö:
    python tools/generate_refrigerant_tables.py
    -> web/src/data/refrigerant-tables.json
    -> android/app/src/main/assets/refrigerant-tables.json

Taulukon rakenne (kylmäaine kohtaisesti):
  pBarAbs[]           : paineet (bar abs)
  bubbleC[]           : kylläis lämpötila (kuplaluvatus)
  dewC[]              : kylläis lämpötila (kastepisara)
  hVapKjKg[]         : höyrystyksen entalpia (kJ/kg)
  hLiqKjKg[]         : nesteen entalpia (kJ/kg)
  rhoVapKgM3[]       : höyryn tiheys (kg/m3)
  superheatC[]       : ylikuumen lämpötila-akseli (C)
  hSuperKjKg[]       : ylikuumen entalpia (kJ/kg) (2D: superheatC x pBarAbs)
  rhoSuperKgM3[]     : ylikuumen tiheys (kg/m3) (2D)
"""

import json
import os
import sys

try:
    from CoolProp.CoolProp import PropsSI
except ImportError:
    sys.exit("CoolProp puuttuu: pip install CoolProp")

REFRIGERANTS = ["R410A", "R32", "R407C", "R134a", "R290"]

# Paineakseli (bar abs). 0,5 -> 60 bar kattaa tyypilliset kylmäaineet.
P_MIN_BAR = 0.5
P_MAX_BAR = 60.0
P_STEP = 0.5

# Ylikuumen lämpötila-akseli (C) suhteessa kylläispisteeseen.
SUPERHEAT_STEPS = [-10.0, -5.0, 0.0, 5.0, 10.0, 15.0, 20.0, 30.0, 40.0, 50.0]


def build_table(fluid: str) -> dict:
    pressures = []
    bubble = []
    dew = []
    h_vap = []
    h_liq = []
    rho_vap = []
    superheat = []
    h_super = []
    rho_super = []

    p = P_MIN_BAR
    while p <= P_MAX_BAR + 1e-9:
        p_pa = p * 1e5
        try:
            t_b = PropsSI("T", "P", p_pa, "Q", 0, fluid) - 273.15
            t_d = PropsSI("T", "P", p_pa, "Q", 1, fluid) - 273.15
            h_g = PropsSI("H", "P", p_pa, "Q", 1, fluid) / 1000.0
            h_f = PropsSI("H", "P", p_pa, "Q", 0, fluid) / 1000.0
            rho_g = PropsSI("D", "P", p_pa, "Q", 1, fluid)
        except Exception:
            # Paine yli kriittisen pisteen: lopeta tämän kylmäaineen taulu.
            break

        pressures.append(round(p, 4))
        bubble.append(round(t_b, 4))
        dew.append(round(t_d, 4))
        h_vap.append(round(h_g, 4))
        h_liq.append(round(h_f, 4))
        rho_vap.append(round(rho_g, 5))

        row_h = []
        row_rho = []
        for dT in SUPERHEAT_STEPS:
            t = t_d + dT
            # Ylikuumen tila: paine + lämpötila. R290 on paineaine, mutta
            # kylmäaineena se toimii näin normaalialueella.
            try:
                h = PropsSI("H", "P", p_pa, "T", t + 273.15, fluid) / 1000.0
                rho = PropsSI("D", "P", p_pa, "T", t + 273.15, fluid)
            except Exception:
                h = float("nan")
                rho = float("nan")
            row_h.append(round(h, 4) if h == h else None)
            row_rho.append(round(rho, 5) if rho == rho else None)
        h_super.append(row_h)
        rho_super.append(row_rho)

        p += P_STEP

    return {
        "name": fluid,
        "pBarAbs": pressures,
        "bubbleC": bubble,
        "dewC": dew,
        "hVapKjKg": h_vap,
        "hLiqKjKg": h_liq,
        "rhoVapKgM3": rho_vap,
        "superheatC": SUPERHEAT_STEPS,
        "hSuperKjKg": h_super,
        "rhoSuperKgM3": rho_super,
    }


def main() -> None:
    root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    payload = {"generatedBy": "CoolProp", "fluids": {}}

    for fluid in REFRIGERANTS:
        table = build_table(fluid)
        payload["fluids"][fluid] = table
        print(f"{fluid}: {len(table['pBarAbs'])} painepistettä, "
              f"{len(table['superheatC'])} ylikuumentaso")

    out_web = os.path.join(root, "web", "src", "data", "refrigerant-tables.json")
    out_android = os.path.join(root, "android", "app", "src", "main", "assets", "refrigerant-tables.json")
    for path in (out_web, out_android):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w", encoding="utf-8") as handle:
            json.dump(payload, handle, separators=(",", ":"))
        print(f"kirjoitettu: {path} ({os.path.getsize(path)} tavua)")


if __name__ == "__main__":
    main()
