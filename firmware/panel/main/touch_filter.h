#pragma once
// v0.2.4 kosketuksen tulkinta (laite + simulaattori):
//  - nappi aktivoituu vasta nostossa (CLICKED) ja vain jos liike < TAP_SLOP_PX ja kesto < TAP_MAX_MS
//  - jos liike ylittaa kynnyksen eika mikaan vierita, painallus perutaan (PRESS_LOST, ei CLICKED)
//  - jos liike ylittaa kynnyksen ja jokin vierittaa (lista, sivupyyhkaisy), LVGL hoitaa eleen
#include <stdbool.h>
#include "lvgl.h"

#define TAP_SLOP_PX 15
#define SCROLL_START_PX 12   // v0.2.27 vierityksen alkukynnys (< TAP_SLOP_PX: vieritys ehtii alkaa ennen perumistarkistusta)
#define TAP_MAX_MS 600
#define TOUCH_READ_MS 10

void touch_filter_attach(lv_indev_t *indev);   // kaaree indevin read_cb:n
bool ui_tap_valid(void);                        // viimeisin ele oli napautus (CLICKED-vartijalle)
void ui_tap_guard(lv_obj_t *obj);               // lisaa CLICKED-vartijan (lisattava ENNEN muita CLICKED-kasittelijoita)
uint32_t touch_idle_ms(void);                  // ms viimeisesta kosketuksesta (flash-kirjoitukset hiljaisiin hetkiin)
// v0.2.8: himmennetty naytto -> ensimmainen kosketus vain herattaa (fn palauttaa true = painallus niellaan)
void touch_filter_set_wake_fn(bool (*fn)(void));
void touch_filter_set_debug(bool on);
// v0.2.29: vaakapyyhkaisy >= SWIPE_MIN_PX (vaaka hallitsee) missa tahansa -> fn(+1 = seuraava sivu, -1 = edellinen)
#define SWIPE_MIN_PX 40
void touch_filter_set_swipe_fn(void (*fn)(int dir));
bool touch_filter_debug(void);
