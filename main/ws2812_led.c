#include "ws2812_led.h"

#include "driver/rmt_tx.h"
#include "esp_check.h"
#include "esp_log.h"
#include "led_strip_encoder.h"

#define WS2812_RESOLUTION_HZ 10000000

static const char *TAG = "ws2812_led";

static rmt_channel_handle_t s_channel = NULL;
static rmt_encoder_handle_t s_encoder = NULL;

esp_err_t ws2812_led_init(void)
{
    rmt_tx_channel_config_t tx_config = {
        .clk_src           = RMT_CLK_SRC_DEFAULT,
        .gpio_num          = CONFIG_WS2812_GPIO,
        .mem_block_symbols = 64,
        .resolution_hz     = WS2812_RESOLUTION_HZ,
        .trans_queue_depth = 4,
    };
    ESP_RETURN_ON_ERROR(rmt_new_tx_channel(&tx_config, &s_channel), TAG,
                        "create RMT TX channel failed");

    led_strip_encoder_config_t encoder_config = {
        .resolution = WS2812_RESOLUTION_HZ,
    };
    ESP_RETURN_ON_ERROR(rmt_new_led_strip_encoder(&encoder_config, &s_encoder), TAG,
                        "create LED strip encoder failed");

    ESP_RETURN_ON_ERROR(rmt_enable(s_channel), TAG, "enable RMT channel failed");

    ESP_LOGI(TAG, "WS2812 initialized on GPIO%d", CONFIG_WS2812_GPIO);
    return ESP_OK;
}

esp_err_t ws2812_led_set_color(uint8_t red, uint8_t green, uint8_t blue)
{
    uint8_t pixel[3] = { green, red, blue };

    rmt_transmit_config_t tx_config = {
        .loop_count = 0,
    };
    return rmt_transmit(s_channel, s_encoder, pixel, sizeof(pixel), &tx_config);
}