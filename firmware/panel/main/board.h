// Guition JC1060P470C_I_W_Y - pinnit lahteineen (ks. LUEMINUT.md "Pinnit ja lahteet")
#pragma once
#include "driver/gpio.h"

// Naytto: JD9165, MIPI-DSI 2 kaistaa @750 Mbps, 1024x600
#define LCD_H_RES              1024
#define LCD_V_RES              600
#define LCD_DSI_LANES          2
#define LCD_DSI_LANE_MBPS      750
#define LCD_DSI_PHY_LDO_CHAN   3      // LDO_VO3 -> VDD_MIPI_DPHY
#define LCD_DSI_PHY_LDO_MV     2500
#define LCD_DPI_CLK_MHZ        52
#define LCD_RST_GPIO           GPIO_NUM_0   // Guition BSP (board_devices.yaml jc1060p470_i_w_y) + I_W_Y V1.0 -kaavio
#define LCD_BL_GPIO            GPIO_NUM_23  // PWM, aktiivinen ylhaalla

// Kosketus GT911 + jaettu I2C (myos ES8311 ja RTC)
#define I2C_SDA_GPIO           GPIO_NUM_7
#define I2C_SCL_GPIO           GPIO_NUM_8
#define I2C_HZ                 400000
// GT911 INT/RST: kaavio sanoo GPIO21/22, mutta Guitionin oma BSP ja NucleoOS
// kayttavat NC (ei ohjata). Ei ohjata -> ei riskia vaarasta osoitteesta.
#define TOUCH_RST_GPIO         GPIO_NUM_NC
#define TOUCH_INT_GPIO         GPIO_NUM_NC

// Audio ES8311 (I2C 0x18 7-bit) + kaiutinvahvistin
#define AUDIO_I2S_MCLK         GPIO_NUM_13
#define AUDIO_I2S_BCLK         GPIO_NUM_12
#define AUDIO_I2S_WS           GPIO_NUM_10
#define AUDIO_I2S_DOUT         GPIO_NUM_9   // P4 -> ES8311 DAC (kaiutin)
#define AUDIO_I2S_DIN          GPIO_NUM_48  // ES8311 ADC (mikrofoni) -> P4, ei kaytossa v0.1
// PA-enable: CONFIG_KV_AUDIO_PA_GPIO (oletus 11), vaihdettavissa NVS:ssa 11/20

// ESP32-C6 (ESP-Hosted SDIO): CLK18 CMD19 D0..D3=14..17, C6 reset GPIO54 (sdkconfig)
// microSD (TF, J1): SDMMC slot 0 IOMUX CLK43 CMD44 D0..D3=39..42, TF_VCC = LDO_VO4 3,3 V (aina päällä), ei CD-pinniä (sdcard.c)

// Releet (projektin suunnitelma; tarkista liittimen silkkipaino!)
#define RELAY_COUNT            4
