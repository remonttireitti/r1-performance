#!/bin/bash
# Paneelin OTA-lahettaja vs Heltecin vastaanottaja (ei vaadi g++:aa: kayttaa ../.hostvenv:n ziglang-kaantajaa)
cd "$(dirname "$0")/.."
Z="../.hostvenv/bin/python -m ziglang"
$Z cc -std=gnu11 -Wall -c main/ota_frame.c -o /tmp/ota_frame.o && $Z c++ -std=c++17 -Wall -fsanitize=address,undefined -I../heltec/src -o /tmp/ota_sender_test test/ota_sender_test.cpp /tmp/ota_frame.o && /tmp/ota_sender_test
