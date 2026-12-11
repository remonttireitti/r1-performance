#!/bin/bash
cd "$(dirname "$0")/.."
M=main; C=$IDF_PATH/components/json/cJSON
[ -z "$IDF_PATH" ] && C=$HOME/esp/esp-idf-v5.5.6/components/json/cJSON
gcc -std=gnu11 -Wall -g -fsanitize=address,undefined -I$M -I$C -o /tmp/r1_host_test test/host_test.c $M/proto.c $M/link_logic.c $M/wd_logic.c $M/rr_logic.c $M/rec_logic.c $M/payload.c $M/temp_labels.c $M/ota_verify.c $M/ui_fmt.c $C/cJSON.c -lm && /tmp/r1_host_test
