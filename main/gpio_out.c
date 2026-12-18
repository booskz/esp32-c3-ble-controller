#include "gpio_out.h"

#include "driver/gpio.h"
#include "esp_check.h"
#include "esp_log.h"
#include "esp_timer.h"
#include "freertos/FreeRTOS.h"
#include "freertos/semphr.h"
#include "freertos/task.h"

#define GPIO_OUT_PIN_COUNT 3

typedef struct {
    int gpio;
    uint8_t mode;
    uint8_t resting;
    uint16_t delay_ms;
    int64_t next_toggle_us;
    int level;
    int single_active;
    int64_t single_until_us;
    uint8_t single_restore;
} pin_state_t;

static const char *TAG = "gpio_out";

static pin_state_t s_pins[GPIO_OUT_PIN_COUNT];
static SemaphoreHandle_t s_mutex;

static const int s_gpios[GPIO_OUT_PIN_COUNT] = {
    CONFIG_CTRL_PIN_1_GPIO,
    CONFIG_CTRL_PIN_2_GPIO,
    CONFIG_CTRL_PIN_3_GPIO,
};

static void pin_set_level(pin_state_t *pin, int level)
{
    pin->level = level;
    gpio_set_level(pin->gpio, level);
}

static void pulse_task(void *arg)
{
    int64_t now;
    uint32_t period_us;

    while (1) {
        now = esp_timer_get_time();

        if (xSemaphoreTake(s_mutex, portMAX_DELAY) == pdTRUE) {
            for (int i = 0; i < GPIO_OUT_PIN_COUNT; i++) {
                pin_state_t *pin = &s_pins[i];

                if (pin->single_active && now >= pin->single_until_us) {
                    pin_set_level(pin, pin->single_restore);
                    pin->single_active = 0;
                }

                if (pin->mode == GPIO_OUT_MODE_PULSE && now >= pin->next_toggle_us) {
                    int next_level = !pin->level;
                    pin_set_level(pin, next_level);

                    period_us = (uint32_t)pin->delay_ms * 1000UL;
                    if (period_us == 0) {
                        period_us = 1000;
                    }
                    pin->next_toggle_us = now + period_us;
                }
            }
            xSemaphoreGive(s_mutex);
        }

        TickType_t delay = pdMS_TO_TICKS(1);
        if (delay == 0) {
            delay = 1;
        }
        vTaskDelay(delay);
    }
}

esp_err_t gpio_out_init(void)
{
    s_mutex = xSemaphoreCreateMutex();
    if (s_mutex == NULL) {
        return ESP_ERR_NO_MEM;
    }

    for (int i = 0; i < GPIO_OUT_PIN_COUNT; i++) {
        gpio_config_t cfg = {
            .pin_bit_mask = 1ULL << s_gpios[i],
            .mode         = GPIO_MODE_OUTPUT,
            .pull_up_en   = GPIO_PULLUP_DISABLE,
            .pull_down_en = GPIO_PULLDOWN_DISABLE,
            .intr_type    = GPIO_INTR_DISABLE,
        };
        ESP_RETURN_ON_ERROR(gpio_config(&cfg), TAG, "gpio_config failed for GPIO%d", s_gpios[i]);

        pin_state_t *pin = &s_pins[i];
        pin->gpio = s_gpios[i];
        pin->mode = GPIO_OUT_MODE_LOW;
        pin->resting = 0;
        pin->delay_ms = 500;
        pin->next_toggle_us = 0;
        pin->level = 0;
        pin->single_active = 0;
        pin->single_until_us = 0;
        pin->single_restore = 0;
        gpio_set_level(s_gpios[i], 0);

        ESP_LOGI(TAG, "pin %d = GPIO%d", i, s_gpios[i]);
    }

    xTaskCreate(pulse_task, "gpio_pulse", 3072, NULL, 5, NULL);
    return ESP_OK;
}

esp_err_t gpio_out_apply(uint8_t index, uint8_t mode, uint16_t delay_ms)
{
    if (index >= GPIO_OUT_PIN_COUNT || mode > GPIO_OUT_MODE_SINGLE) {
        return ESP_ERR_INVALID_ARG;
    }

    xSemaphoreTake(s_mutex, portMAX_DELAY);

    pin_state_t *pin = &s_pins[index];
    pin->delay_ms = delay_ms;

    switch (mode) {
    case GPIO_OUT_MODE_LOW:
        pin->mode = GPIO_OUT_MODE_LOW;
        pin->resting = 0;
        pin->single_active = 0;
        pin_set_level(pin, 0);
        break;

    case GPIO_OUT_MODE_HIGH:
        pin->mode = GPIO_OUT_MODE_HIGH;
        pin->resting = 1;
        pin->single_active = 0;
        pin_set_level(pin, 1);
        break;

    case GPIO_OUT_MODE_PULSE:
        pin->mode = GPIO_OUT_MODE_PULSE;
        pin->single_active = 0;
        pin_set_level(pin, 1);
        pin->next_toggle_us = esp_timer_get_time() + (uint32_t)delay_ms * 1000UL;
        break;

    case GPIO_OUT_MODE_SINGLE:
    default:
        if (pin->mode == GPIO_OUT_MODE_PULSE) {
            pin->mode = pin->resting ? GPIO_OUT_MODE_HIGH : GPIO_OUT_MODE_LOW;
        }
        pin->single_restore = pin->resting;
        pin->single_active = 1;
        pin_set_level(pin, !pin->resting);
        pin->single_until_us = esp_timer_get_time() + (uint32_t)delay_ms * 1000UL;
        break;
    }

    xSemaphoreGive(s_mutex);

    ESP_LOGI(TAG, "pin %d: mode=%d delay=%ums", index, mode, delay_ms);
    return ESP_OK;
}

void gpio_out_get_state(uint8_t index, uint8_t *mode, uint16_t *delay_ms)
{
    if (index >= GPIO_OUT_PIN_COUNT || mode == NULL || delay_ms == NULL) {
        return;
    }

    xSemaphoreTake(s_mutex, portMAX_DELAY);
    *mode = s_pins[index].mode;
    *delay_ms = s_pins[index].delay_ms;
    xSemaphoreGive(s_mutex);
}