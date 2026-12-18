#include "esp_log.h"
#include "freertos/FreeRTOS.h"
#include "freertos/task.h"

#include "ble_server.h"
#include "gpio_out.h"
#include "ws2812_led.h"

static const char *TAG = "main";

void app_main(void)
{
    ESP_LOGI(TAG, "BLE RGB + GPIO controller starting");

    ESP_ERROR_CHECK(ws2812_led_init());
    ESP_ERROR_CHECK(gpio_out_init());
    ESP_ERROR_CHECK(ble_server_init());

    while (1) {
        vTaskDelay(pdMS_TO_TICKS(1000));
    }
}