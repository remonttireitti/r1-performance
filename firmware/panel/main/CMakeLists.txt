idf_component_register(SRCS "app_main.c" "display.c" "wifi_mgr.c" "hosted_info.c" "touch_filter.c"
                            "cfg.c" "proto.c" "link_logic.c" "wd_logic.c" "rr_logic.c" "rec_logic.c" "supervisor.c" "heltec.c" "heltec_ota.c" "ota_frame.c"
                            "payload.c" "temp_labels.c" "cloud.c" "ota_panel.c" "ota_verify.c"
                            "ui.c" "ui_theme.c" "ui_wifi.c" "ui_backend.c" "ui_fmt.c" "ui_pages_common.c" "ui_diagram.c" "ui_measure.c" "ui_analyst.c" "ui_sensors.c" "ui_settings.c" "ui_nochange.c"
                            "font_inter_16.c" "font_inter_20.c" "font_inter_24.c" "font_inter_32.c" "font_inter_48.c" "font_inter_88.c"
                       INCLUDE_DIRS "."
                       EMBED_TXTFILES "ota_pub.pem"
                       REQUIRES esp_lvgl_port esp_lcd esp_driver_ledc esp_driver_i2c esp_driver_gpio esp_driver_uart esp_rom nvs_flash
                                esp_wifi esp_netif esp_event esp_timer esp_app_format esp_hw_support lwip mbedtls esp_http_client esp_https_ota json app_update esp-tls)
# samat arvot eivat mitatoi nayttoa (ks. ui_nochange.c)
foreach(f lv_obj_set_local_style_prop lv_label_set_text lv_label_set_text_fmt)
    target_link_libraries(${COMPONENT_LIB} INTERFACE "-Wl,--wrap=${f}" "-u __wrap_${f}")
endforeach()
target_compile_options(${COMPONENT_LIB} PRIVATE -Wno-format-truncation)
