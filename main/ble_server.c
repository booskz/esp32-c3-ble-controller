#include "ble_server.h"

#include <assert.h>
#include <string.h>

#include "esp_log.h"
#include "nvs_flash.h"

#include "esp_check.h"
#include "host/ble_hs.h"
#include "host/util/util.h"
#include "services/gap/ble_svc_gap.h"
#include "services/gatt/ble_svc_gatt.h"
#include "nimble/nimble_port.h"
#include "nimble/nimble_port_freertos.h"

#include "gpio_out.h"
#include "ws2812_led.h"

#define BLE_DEVICE_NAME "C3-CTRL"

#define GATT_SVC_UUID      0x00FF
#define GATT_CHR_RGB_UUID  0xFF01
#define GATT_CHR_PIN_UUID  0xFF02

#define RGB_VAL_LEN 4
#define PIN_VAL_LEN 6

static const char *TAG = "ble_server";

static uint8_t s_rgb_value[RGB_VAL_LEN] = { 255, 0, 0, 255 };
static uint8_t s_pin_value[PIN_VAL_LEN] = { 0, 0, 0, 0, 0, 0 };

static uint16_t s_rgb_handle;
static uint16_t s_pin_handle;

void ble_store_config_init(void);

static int ble_server_gap_event(struct ble_gap_event *event, void *arg);

static void apply_rgb(const uint8_t *value)
{
    uint8_t r = value[0];
    uint8_t g = value[1];
    uint8_t b = value[2];
    uint8_t brightness = value[3];

    r = (uint8_t)((uint16_t)r * brightness / 255);
    g = (uint8_t)((uint16_t)g * brightness / 255);
    b = (uint8_t)((uint16_t)b * brightness / 255);

    ws2812_led_set_color(r, g, b);
    ESP_LOGI(TAG, "RGB(%d,%d,%d) brightness=%d", value[0], value[1], value[2], brightness);
}

static void apply_pin(const uint8_t *value)
{
    uint8_t index = value[0];
    uint8_t mode = value[1];
    uint16_t delay_ms = (uint16_t)(value[2] | (value[3] << 8));

    gpio_out_apply(index, mode, delay_ms);
}

static int gatt_svr_access(uint16_t conn_handle, uint16_t attr_handle,
                           struct ble_gatt_access_ctxt *ctxt, void *arg)
{
    int rc;

    switch (ctxt->op) {
    case BLE_GATT_ACCESS_OP_READ_CHR:
        if (attr_handle == s_rgb_handle) {
            rc = os_mbuf_append(ctxt->om, s_rgb_value, sizeof(s_rgb_value));
            return rc == 0 ? 0 : BLE_ATT_ERR_INSUFFICIENT_RES;
        }
        if (attr_handle == s_pin_handle) {
            rc = os_mbuf_append(ctxt->om, s_pin_value, sizeof(s_pin_value));
            return rc == 0 ? 0 : BLE_ATT_ERR_INSUFFICIENT_RES;
        }
        return BLE_ATT_ERR_ATTR_NOT_FOUND;

    case BLE_GATT_ACCESS_OP_WRITE_CHR:
        if (attr_handle == s_rgb_handle) {
            if (OS_MBUF_PKTLEN(ctxt->om) != sizeof(s_rgb_value)) {
                return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
            }
            rc = ble_hs_mbuf_to_flat(ctxt->om, s_rgb_value, sizeof(s_rgb_value), NULL);
            if (rc != 0) {
                return BLE_ATT_ERR_UNLIKELY;
            }
            apply_rgb(s_rgb_value);
            return 0;
        }
        if (attr_handle == s_pin_handle) {
            if (OS_MBUF_PKTLEN(ctxt->om) != sizeof(s_pin_value)) {
                return BLE_ATT_ERR_INVALID_ATTR_VALUE_LEN;
            }
            rc = ble_hs_mbuf_to_flat(ctxt->om, s_pin_value, sizeof(s_pin_value), NULL);
            if (rc != 0) {
                return BLE_ATT_ERR_UNLIKELY;
            }
            apply_pin(s_pin_value);
            return 0;
        }
        return BLE_ATT_ERR_ATTR_NOT_FOUND;

    default:
        return BLE_ATT_ERR_UNLIKELY;
    }
}

static const struct ble_gatt_svc_def gatt_svr_svcs[] = {
    {
        .type = BLE_GATT_SVC_TYPE_PRIMARY,
        .uuid = BLE_UUID16_DECLARE(GATT_SVC_UUID),
        .characteristics = (struct ble_gatt_chr_def[]) {
            {
                .uuid = BLE_UUID16_DECLARE(GATT_CHR_RGB_UUID),
                .access_cb = gatt_svr_access,
                .flags = BLE_GATT_CHR_F_READ | BLE_GATT_CHR_F_WRITE,
                .val_handle = &s_rgb_handle,
            },
            {
                .uuid = BLE_UUID16_DECLARE(GATT_CHR_PIN_UUID),
                .access_cb = gatt_svr_access,
                .flags = BLE_GATT_CHR_F_READ | BLE_GATT_CHR_F_WRITE,
                .val_handle = &s_pin_handle,
            },
            { 0 },
        },
    },
    { 0 },
};

static void gatt_svr_register_cb(struct ble_gatt_register_ctxt *ctxt, void *arg)
{
    switch (ctxt->op) {
    case BLE_GATT_REGISTER_OP_SVC:
        ESP_LOGD(TAG, "registered service handle=%d", ctxt->svc.handle);
        break;
    case BLE_GATT_REGISTER_OP_CHR:
        ESP_LOGD(TAG, "registered characteristic def_handle=%d val_handle=%d",
                 ctxt->chr.def_handle, ctxt->chr.val_handle);
        break;
    default:
        break;
    }
}

static int gatt_svr_init(void)
{
    int rc = ble_gatts_count_cfg(gatt_svr_svcs);
    if (rc != 0) {
        return rc;
    }
    return ble_gatts_add_svcs(gatt_svr_svcs);
}

static void ble_server_advertise(void)
{
    static const ble_uuid16_t svc_uuid = BLE_UUID16_INIT(GATT_SVC_UUID);

    struct ble_hs_adv_fields fields;
    memset(&fields, 0, sizeof(fields));

    fields.flags = BLE_HS_ADV_F_DISC_GEN | BLE_HS_ADV_F_BREDR_UNSUP;
    fields.uuids16 = &svc_uuid;
    fields.num_uuids16 = 1;
    fields.uuids16_is_complete = 1;

    const char *name = ble_svc_gap_device_name();
    fields.name = (const uint8_t *)name;
    fields.name_len = strlen(name);
    fields.name_is_complete = 1;

    int rc = ble_gap_adv_set_fields(&fields);
    assert(rc == 0);

    struct ble_gap_adv_params adv_params = {
        .conn_mode = BLE_GAP_CONN_MODE_UND,
        .disc_mode = BLE_GAP_DISC_MODE_GEN,
    };
    rc = ble_gap_adv_start(BLE_OWN_ADDR_PUBLIC, NULL, BLE_HS_FOREVER, &adv_params,
                           ble_server_gap_event, NULL);
    assert(rc == 0);

    ESP_LOGI(TAG, "advertising as \"%s\"", BLE_DEVICE_NAME);
}

static int ble_server_gap_event(struct ble_gap_event *event, void *arg)
{
    switch (event->type) {
    case BLE_GAP_EVENT_CONNECT:
        if (event->connect.status == 0) {
            ESP_LOGI(TAG, "connected, handle=%d", event->connect.conn_handle);
        } else {
            ble_server_advertise();
        }
        return 0;

    case BLE_GAP_EVENT_DISCONNECT:
        ESP_LOGI(TAG, "disconnected, reason=%d", event->disconnect.reason);
        ble_server_advertise();
        return 0;

    case BLE_GAP_EVENT_ADV_COMPLETE:
        ble_server_advertise();
        return 0;

    default:
        return 0;
    }
}

static void ble_server_on_sync(void)
{
    int rc = ble_hs_util_ensure_addr(0);
    assert(rc == 0);
    ble_server_advertise();
}

static void ble_server_on_reset(int reason)
{
    ESP_LOGE(TAG, "host reset, reason=%d", reason);
}

static void ble_server_host_task(void *param)
{
    ESP_LOGI(TAG, "host task started");
    nimble_port_run();
    nimble_port_freertos_deinit();
}

esp_err_t ble_server_init(void)
{
    esp_err_t ret = nvs_flash_init();
    if (ret == ESP_ERR_NVS_NO_FREE_PAGES || ret == ESP_ERR_NVS_NEW_VERSION_FOUND) {
        ESP_ERROR_CHECK(nvs_flash_erase());
        ret = nvs_flash_init();
    }
    ESP_RETURN_ON_ERROR(ret, TAG, "nvs_flash_init failed");

    ret = nimble_port_init();
    if (ret != ESP_OK) {
        ESP_LOGE(TAG, "nimble_port_init failed (%d)", ret);
        return ret;
    }

    ble_hs_cfg.reset_cb = ble_server_on_reset;
    ble_hs_cfg.sync_cb = ble_server_on_sync;
    ble_hs_cfg.gatts_register_cb = gatt_svr_register_cb;
    ble_hs_cfg.store_status_cb = ble_store_util_status_rr;
    ble_hs_cfg.sm_io_cap = BLE_HS_IO_NO_INPUT_OUTPUT;
    ble_hs_cfg.sm_sc = 0;

    ble_svc_gap_init();
    ble_svc_gatt_init();

    int rc = gatt_svr_init();
    if (rc != 0) {
        ESP_LOGE(TAG, "gatt_svr_init failed (%d)", rc);
        return ESP_FAIL;
    }

    rc = ble_svc_gap_device_name_set(BLE_DEVICE_NAME);
    if (rc != 0) {
        ESP_LOGE(TAG, "set device name failed (%d)", rc);
        return ESP_FAIL;
    }

    ble_store_config_init();

    nimble_port_freertos_init(ble_server_host_task);
    return ESP_OK;
}