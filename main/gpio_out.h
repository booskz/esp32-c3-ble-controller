#pragma once

#include <stdint.h>
#include "esp_err.h"

#define GPIO_OUT_MODE_LOW    0
#define GPIO_OUT_MODE_HIGH   1
#define GPIO_OUT_MODE_PULSE  2
#define GPIO_OUT_MODE_SINGLE 3

esp_err_t gpio_out_init(void);
esp_err_t gpio_out_apply(uint8_t index, uint8_t mode, uint16_t delay_ms);
void gpio_out_get_state(uint8_t index, uint8_t *mode, uint16_t *delay_ms);