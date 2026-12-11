#include "rr_logic.h"
const char *rr_text(rr_t r)
{
    switch (r) {
    case RR_POWERON: return "Virta kytketty";
    case RR_SOFTWARE: return "Ohjelmallinen uudelleenkäynnistys";
    case RR_PANIC: return "Ohjelmavirhe (paniikki)";
    case RR_INT_WDT: return "Vahtikoira: keskeytys jumissa";
    case RR_TASK_WDT: return "Vahtikoira: tehtävä jumissa";
    case RR_OTHER_WDT: return "Vahtikoira (muu)";
    case RR_BROWNOUT: return "Jännitekatko (brownout)";
    case RR_EXT: return "Ulkoinen reset";
    case RR_DEEPSLEEP: return "Herätys syväunesta";
    case RR_SUP_UI: return "Vahtikoira: käyttöliittymä seisoi";
    case RR_SUP_UART: return "Vahtikoira: Heltec-lukija seisoi";
    case RR_SUP_NET: return "Vahtikoira: verkkotehtävä seisoi";
    case RR_SUP_OTA: return "Vahtikoira: päivitys seisoi";
    case RR_SUP_OTHER: return "Vahtikoira (muu)";
    case RR_USER: return "Käynnistetty uudelleen näytöltä";
    case RR_OTA_DONE: return "Päivityksen jälkeinen käynnistys";
    default: return "Tuntematon";
    }
}
int rr_is_fault(rr_t r)
{
    switch (r) {
    case RR_PANIC: case RR_INT_WDT: case RR_TASK_WDT: case RR_OTHER_WDT: case RR_BROWNOUT:
    case RR_SUP_UI: case RR_SUP_UART: case RR_SUP_NET: case RR_SUP_OTA: case RR_SUP_OTHER: return 1;
    default: return 0;
    }
}
rr_t rr_resolve(rr_t esp, rr_t custom)
{
    if (custom > RR_UNKNOWN && custom < RR_COUNT && (esp == RR_SOFTWARE || esp == RR_UNKNOWN)) return custom;
    return esp;
}
