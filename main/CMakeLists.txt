idf_component_register(
    SRCS "main.c"
         "ble_server.c"
         "gpio_out.c"
         "ws2812_led.c"
         "led_strip_encoder.c"
    INCLUDE_DIRS "."
    PRIV_REQUIRES bt nvs_flash esp_driver_rmt esp_driver_gpio esp_timer
)