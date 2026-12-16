#!/bin/bash
# PC-simulaattori (ei SDL:aa): gcc + LVGL 9.5 -> ../shots/*.png
set -e
cd "$(dirname "$0")"
IDF_PATH=${IDF_PATH:-$HOME/esp/esp-idf-v5.5.6}
L=../managed_components/lvgl__lvgl
mkdir -p obj ../shots
if [ ! -f obj/liblvgl.a ]; then
  find $L/src -name "*.c" | while read f; do o=obj/lv_$(echo $f | md5sum | cut -c1-10).o; echo "$f $o"; done > obj/list
  cat obj/list | xargs -P 8 -n 2 sh -c 'gcc -O1 -w -DLV_CONF_INCLUDE_SIMPLE -I. -I'$L' -c "$0" -o "$1"'
  ar rcs obj/liblvgl.a obj/lv_*.o
fi
M=../main
gcc -O1 -g -Wall -Wno-unused-value -Wno-format -Wno-unused-function -Wno-format-truncation -DLV_CONF_INCLUDE_SIMPLE -I. -Iinclude -I$M -I$L -I$IDF_PATH/components/json/cJSON -o sim \
  main.c stubs.c shims.c $M/proto.c $M/link_logic.c $M/cfg.c $M/ota_verify.c $M/ui_fmt.c $M/rr_logic.c \
  $M/ui.c $M/ui_theme.c $M/ui_wifi.c $M/ui_pages_common.c $M/ui_diagram.c $M/ui_measure.c $M/ui_analyst.c $M/ui_sensors.c $M/ui_settings.c $M/touch_filter.c $M/ui_nochange.c $M/payload.c $M/temp_labels.c \
  $M/font_inter_16.c $M/font_inter_20.c $M/font_inter_24.c $M/font_inter_32.c $M/font_inter_48.c $M/font_inter_88.c $IDF_PATH/components/json/cJSON/cJSON.c \
  obj/liblvgl.a -lm -Wl,--wrap=lv_obj_set_local_style_prop -Wl,--wrap=lv_label_set_text -Wl,--wrap=lv_label_set_text_fmt
./sim
cd ../shots && for f in *.ppm; do python3 -c "from PIL import Image; Image.open('$f').save('${f%.ppm}.png')" && rm "$f"; done
ls
