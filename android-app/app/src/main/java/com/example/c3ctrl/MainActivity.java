package com.example.c3ctrl;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCallback;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothGattService;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanResult;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class MainActivity extends Activity {

    private static final String TARGET_NAME = "C3-CTRL";
    private static final UUID SERVICE_UUID = UUID.fromString("000000ff-0000-1000-8000-00805f9b34fb");
    private static final UUID CHR_RGB_UUID  = UUID.fromString("0000ff01-0000-1000-8000-00805f9b34fb");
    private static final UUID CHR_PIN_UUID  = UUID.fromString("0000ff02-0000-1000-8000-00805f9b34fb");

    private static final int[] SUPPORTED_GPIOS = {3, 4, 5};
    private static final String[] MODE_NAMES = {"低", "高", "连续脉冲", "单次脉冲"};

    private static final int COLOR_PRIMARY = Color.parseColor("#0B7BFF");
    private static final int COLOR_DANGER  = Color.parseColor("#E5484D");
    private static final int COLOR_GRAY    = Color.parseColor("#8A8F98");
    private static final int COLOR_GREEN   = Color.parseColor("#30A46C");
    private static final int COLOR_ORANGE  = Color.parseColor("#F76B15");
    private static final int COLOR_TEXT    = Color.parseColor("#1F2329");
    private static final int COLOR_SUBTEXT = Color.parseColor("#555B63");
    private static final int COLOR_BG      = Color.parseColor("#F2F3F5");

    private static final int REQ_PERMISSIONS = 1;
    private static final String PREFS = "c3ctrl";
    private static final String KEY_PIN_CARDS = "pin_cards";
    private static final String KEY_R = "rgb_r";
    private static final String KEY_G = "rgb_g";
    private static final String KEY_B = "rgb_b";
    private static final String KEY_BRIGHT = "rgb_bright";

    private final Handler handler = new Handler(Looper.getMainLooper());

    private BluetoothAdapter adapter;
    private BluetoothLeScanner scanner;
    private BluetoothGatt gatt;
    private BluetoothGattCharacteristic chrRgb;
    private BluetoothGattCharacteristic chrPin;
    private boolean scanning = false;
    private ScanCallback scanCallback;

    private SharedPreferences prefs;

    private TextView status;
    private TextView labelR, labelG, labelB, labelBright;
    private SeekBar seekR, seekG, seekB, seekBright;
    private LinearLayout rgbBody;
    private TextView rgbExpand;
    private LinearLayout pinContainer;
    private final List<PinCard> pinCards = new ArrayList<>();

    private static class PinCard {
        final int gpio;
        final LinearLayout card;
        final EditText delay;

        PinCard(int gpio, LinearLayout card, EditText delay) {
            this.gpio = gpio;
            this.card = card;
            this.delay = delay;
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        buildUi();
        loadPinCards();
        requestNeededPermissions();
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(16);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(COLOR_BG);
        scroll.addView(root);
        setContentView(scroll);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label("C3 BLE 控制器", 20, true, COLOR_TEXT);
        header.addView(title, weightLp(1));
        Button addBtn = roundButton("+", COLOR_PRIMARY);
        addBtn.setOnClickListener(v -> showAddPinDialog());
        header.addView(addBtn);
        root.addView(header, marginLp(0, 0, 0, 12));

        status = label("状态：未连接", 14, false, COLOR_SUBTEXT);
        root.addView(status, marginLp(0, 0, 0, 12));

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        Button scanBtn = styledButton("扫描连接", COLOR_PRIMARY);
        scanBtn.setOnClickListener(v -> startBle());
        Button disBtn = styledButton("断开", COLOR_DANGER);
        disBtn.setOnClickListener(v -> disconnect());
        btnRow.addView(scanBtn, weightLp(1));
        btnRow.addView(gap(8));
        btnRow.addView(disBtn, weightLp(1));
        root.addView(btnRow, marginLp(0, 0, 0, 14));

        root.addView(buildRgbCard(), marginLp(0, 0, 0, 14));

        TextView pinTitle = label("GPIO 引脚", 16, true, COLOR_TEXT);
        root.addView(pinTitle, marginLp(0, 0, 0, 8));

        pinContainer = new LinearLayout(this);
        pinContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(pinContainer);
    }

    private LinearLayout buildRgbCard() {
        LinearLayout card = card();

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(label("RGB 颜色与亮度", 16, true, COLOR_TEXT), weightLp(1));
        rgbExpand = label("▸", 18, true, COLOR_SUBTEXT);
        header.addView(rgbExpand);
        header.setOnClickListener(v -> toggleRgb());
        card.addView(header);

        rgbBody = new LinearLayout(this);
        rgbBody.setOrientation(LinearLayout.VERTICAL);
        rgbBody.setVisibility(View.GONE);
        card.addView(rgbBody);

        int r = prefs.getInt(KEY_R, 0);
        int g = prefs.getInt(KEY_G, 0);
        int b = prefs.getInt(KEY_B, 0);
        int bright = prefs.getInt(KEY_BRIGHT, 0);

        labelR = label("R = " + r, 14, false, COLOR_SUBTEXT);
        seekR = seek(255, r);
        rgbBody.addView(labelR);
        rgbBody.addView(seekR);

        labelG = label("G = " + g, 14, false, COLOR_SUBTEXT);
        seekG = seek(255, g);
        rgbBody.addView(labelG);
        rgbBody.addView(seekG);

        labelB = label("B = " + b, 14, false, COLOR_SUBTEXT);
        seekB = seek(255, b);
        rgbBody.addView(labelB);
        rgbBody.addView(seekB);

        labelBright = label("亮度 = " + bright, 14, false, COLOR_SUBTEXT);
        seekBright = seek(255, bright);
        rgbBody.addView(labelBright);
        rgbBody.addView(seekBright);

        SeekBar.OnSeekBarChangeListener colorListener = new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                onColorChanged();
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
            }
        };
        seekR.setOnSeekBarChangeListener(colorListener);
        seekG.setOnSeekBarChangeListener(colorListener);
        seekB.setOnSeekBarChangeListener(colorListener);
        seekBright.setOnSeekBarChangeListener(colorListener);

        return card;
    }

    private void toggleRgb() {
        boolean show = rgbBody.getVisibility() != View.VISIBLE;
        rgbBody.setVisibility(show ? View.VISIBLE : View.GONE);
        rgbExpand.setText(show ? "▾" : "▸");
    }

    private PinCard addPinCard(int gpio, int delayMs) {
        LinearLayout card = card();
        card.addView(label("GPIO" + gpio, 17, true, COLOR_TEXT), marginLp(0, 0, 0, 10));

        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        Button low = styledButton("低", COLOR_GRAY);
        Button high = styledButton("高", COLOR_GREEN);
        row1.addView(low, weightLp(1));
        row1.addView(gap(8));
        row1.addView(high, weightLp(1));
        card.addView(row1, marginLp(0, 0, 0, 8));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        Button pulse = styledButton("连续脉冲", COLOR_ORANGE);
        Button single = styledButton("单次脉冲", COLOR_PRIMARY);
        row2.addView(pulse, weightLp(1));
        row2.addView(gap(8));
        row2.addView(single, weightLp(1));
        card.addView(row2, marginLp(0, 0, 0, 10));

        LinearLayout row3 = new LinearLayout(this);
        row3.setOrientation(LinearLayout.HORIZONTAL);
        row3.setGravity(Gravity.CENTER_VERTICAL);
        row3.addView(label("延时 ms", 14, false, COLOR_SUBTEXT));
        row3.addView(gap(10));
        EditText delayEt = edit("500", delayMs);
        row3.addView(delayEt);
        card.addView(row3);

        PinCard pc = new PinCard(gpio, card, delayEt);
        low.setOnClickListener(v -> writePin(pc, 0));
        high.setOnClickListener(v -> writePin(pc, 1));
        pulse.setOnClickListener(v -> writePin(pc, 2));
        single.setOnClickListener(v -> writePin(pc, 3));
        card.setOnLongClickListener(v -> {
            showDeleteDialog(pc);
            return true;
        });

        pinCards.add(pc);
        pinContainer.addView(card, marginLp(0, 0, 0, 14));
        return pc;
    }

    private void showAddPinDialog() {
        LinearLayout wrap = new LinearLayout(this);
        int p = dp(20);
        wrap.setPadding(p, dp(10), p, 0);
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setHint("例如 3");
        wrap.addView(input, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(this)
                .setTitle("添加 GPIO 引脚")
                .setMessage("输入板子上的 GPIO 号，当前固件支持 3 / 4 / 5")
                .setView(wrap)
                .setPositiveButton("添加", (d, w) -> {
                    int gpio = parseInt(input.getText().toString().trim(), -1);
                    if (gpioToIndex(gpio) < 0) {
                        toast("仅支持 GPIO3 / GPIO4 / GPIO5");
                        return;
                    }
                    if (hasGpio(gpio)) {
                        toast("GPIO" + gpio + " 已添加");
                        return;
                    }
                    addPinCard(gpio, 500);
                    savePinCards();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void showDeleteDialog(PinCard pc) {
        new AlertDialog.Builder(this)
                .setTitle("删除引脚")
                .setMessage("确定删除 GPIO" + pc.gpio + " 的控制卡片吗？")
                .setPositiveButton("删除", (d, w) -> {
                    pinContainer.removeView(pc.card);
                    pinCards.remove(pc);
                    savePinCards();
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void loadPinCards() {
        String data = prefs.getString(KEY_PIN_CARDS, "");
        if (data.isEmpty()) {
            return;
        }
        for (String line : data.split("\n")) {
            String[] parts = line.split(",");
            if (parts.length < 2) {
                continue;
            }
            int gpio = parseInt(parts[0], -1);
            int delay = parseInt(parts[1], 500);
            if (gpioToIndex(gpio) >= 0) {
                addPinCard(gpio, delay);
            }
        }
    }

    private void savePinCards() {
        StringBuilder sb = new StringBuilder();
        for (PinCard pc : pinCards) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(pc.gpio).append(',').append(parseMs(pc.delay));
        }
        prefs.edit().putString(KEY_PIN_CARDS, sb.toString()).apply();
    }

    private int gpioToIndex(int gpio) {
        for (int i = 0; i < SUPPORTED_GPIOS.length; i++) {
            if (SUPPORTED_GPIOS[i] == gpio) {
                return i;
            }
        }
        return -1;
    }

    private boolean hasGpio(int gpio) {
        for (PinCard pc : pinCards) {
            if (pc.gpio == gpio) {
                return true;
            }
        }
        return false;
    }

    private int parseInt(String s, int fallback) {
        try {
            return Integer.parseInt(s.trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(14);
        c.setPadding(pad, pad, pad, pad);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.WHITE);
        bg.setCornerRadius(dp(12));
        c.setBackground(bg);
        return c;
    }

    private TextView label(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) {
            t.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return t;
    }

    private Button styledButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(8));
        b.setBackground(bg);
        int p = dp(6);
        b.setPadding(p, p, p, p);
        return b;
    }

    private Button roundButton(String text, int color) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextColor(Color.WHITE);
        b.setTextSize(20);
        b.setAllCaps(false);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        int size = dp(40);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(10));
        b.setBackground(bg);
        b.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        b.setGravity(Gravity.CENTER);
        return b;
    }

    private EditText edit(String hint, int value) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(String.valueOf(value));
        e.setInputType(InputType.TYPE_CLASS_NUMBER);
        e.setWidth(dp(120));
        return e;
    }

    private SeekBar seek(int max, int init) {
        SeekBar sb = new SeekBar(this);
        sb.setMax(max);
        sb.setProgress(init);
        return sb;
    }

    private View gap(int w) {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(w), 1));
        return v;
    }

    private LinearLayout.LayoutParams weightLp(int w) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, w);
        lp.setMargins(dp(3), 0, dp(3), 0);
        return lp;
    }

    private LinearLayout.LayoutParams marginLp(int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(l), dp(t), dp(r), dp(b));
        return lp;
    }

    private void requestNeededPermissions() {
        if (Build.VERSION.SDK_INT >= 31) {
            if (checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED
                    || checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{
                        Manifest.permission.BLUETOOTH_SCAN,
                        Manifest.permission.BLUETOOTH_CONNECT
                }, REQ_PERMISSIONS);
            } else {
                startBle();
            }
        } else {
            if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, REQ_PERMISSIONS);
            } else {
                startBle();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMISSIONS) {
            startBle();
        }
    }

    @SuppressLint("MissingPermission")
    private void startBle() {
        BluetoothManager manager = (BluetoothManager) getSystemService(Context.BLUETOOTH_SERVICE);
        if (manager == null) {
            setStatus("蓝牙服务不可用");
            return;
        }
        adapter = manager.getAdapter();
        if (adapter == null || !adapter.isEnabled()) {
            setStatus("请先打开蓝牙，再点扫描连接");
            return;
        }
        scanner = adapter.getBluetoothLeScanner();
        if (scanner == null) {
            setStatus("无法获取蓝牙扫描器");
            return;
        }
        startScan();
    }

    @SuppressLint("MissingPermission")
    private void startScan() {
        if (scanning) {
            return;
        }
        scanning = true;
        setStatus("正在扫描 " + TARGET_NAME + " ...");

        scanCallback = new ScanCallback() {
            @Override
            public void onScanResult(int callbackType, ScanResult result) {
                BluetoothDevice device = result.getDevice();
                String name = device.getName();
                if (name != null && name.contains(TARGET_NAME)) {
                    if (scanning) {
                        scanning = false;
                        scanner.stopScan(this);
                    }
                    connect(device);
                }
            }

            @Override
            public void onScanFailed(int errorCode) {
                scanning = false;
                setStatus("扫描失败 code=" + errorCode);
            }
        };
        scanner.startScan(scanCallback);
    }

    @SuppressLint("MissingPermission")
    private void connect(BluetoothDevice device) {
        setStatus("找到 " + device.getName() + "，正在连接...");
        if (gatt != null) {
            gatt.close();
            gatt = null;
        }
        gatt = device.connectGatt(this, false, gattCallback);
    }

    private final BluetoothGattCallback gattCallback = new BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        @Override
        public void onConnectionStateChange(BluetoothGatt g, int status, int newState) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                setStatus("已连接，正在发现服务...");
                handler.post(g::discoverServices);
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                setStatus("已断开");
                gatt = null;
            }
        }

        @Override
        public void onServicesDiscovered(BluetoothGatt g, int status) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                setStatus("服务发现失败");
                return;
            }
            BluetoothGattService service = g.getService(SERVICE_UUID);
            if (service == null) {
                setStatus("未找到服务 0x00FF");
                return;
            }
            chrRgb = service.getCharacteristic(CHR_RGB_UUID);
            chrPin = service.getCharacteristic(CHR_PIN_UUID);
            if (chrRgb == null || chrPin == null) {
                setStatus("未找到目标特征");
                return;
            }
            setStatus("已就绪，可控制");
            writeRgb();
        }
    };

    private void onColorChanged() {
        labelR.setText("R = " + seekR.getProgress());
        labelG.setText("G = " + seekG.getProgress());
        labelB.setText("B = " + seekB.getProgress());
        labelBright.setText("亮度 = " + seekBright.getProgress());
        writeRgb();
        prefs.edit()
                .putInt(KEY_R, seekR.getProgress())
                .putInt(KEY_G, seekG.getProgress())
                .putInt(KEY_B, seekB.getProgress())
                .putInt(KEY_BRIGHT, seekBright.getProgress())
                .apply();
    }

    @SuppressLint("MissingPermission")
    private void writeRgb() {
        if (gatt == null || chrRgb == null) {
            return;
        }
        byte[] value = new byte[4];
        value[0] = (byte) seekR.getProgress();
        value[1] = (byte) seekG.getProgress();
        value[2] = (byte) seekB.getProgress();
        value[3] = (byte) seekBright.getProgress();
        chrRgb.setValue(value);
        gatt.writeCharacteristic(chrRgb);
    }

    @SuppressLint("MissingPermission")
    private void writePin(PinCard pc, int mode) {
        int index = gpioToIndex(pc.gpio);
        if (index < 0) {
            setStatus("不支持的 GPIO" + pc.gpio);
            return;
        }
        if (gatt == null || chrPin == null) {
            setStatus("未连接，无法控制引脚");
            return;
        }
        int delay = parseMs(pc.delay);

        byte[] value = new byte[6];
        value[0] = (byte) index;
        value[1] = (byte) mode;
        value[2] = (byte) (delay & 0xff);
        value[3] = (byte) ((delay >> 8) & 0xff);
        value[4] = 0;
        value[5] = 0;

        chrPin.setValue(value);
        gatt.writeCharacteristic(chrPin);
        setStatus("GPIO" + pc.gpio + " → " + MODE_NAMES[mode] + "，延时 " + delay + "ms");
    }

    private int parseMs(EditText edit) {
        try {
            int v = Integer.parseInt(edit.getText().toString().trim());
            if (v < 0) {
                v = 0;
            }
            if (v > 65535) {
                v = 65535;
            }
            return v;
        } catch (NumberFormatException e) {
            return 500;
        }
    }

    @SuppressLint("MissingPermission")
    private void disconnect() {
        if (gatt != null) {
            gatt.disconnect();
            gatt.close();
            gatt = null;
        }
        chrRgb = null;
        chrPin = null;
        setStatus("已断开");
    }

    private void setStatus(final String text) {
        runOnUiThread(() -> {
            if (status != null) {
                status.setText("状态：" + text);
            }
        });
    }

    @Override
    protected void onPause() {
        super.onPause();
        savePinCards();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (scanner != null && scanning && scanCallback != null) {
            try {
                scanner.stopScan(scanCallback);
            } catch (Exception ignored) {
            }
        }
        disconnect();
    }
}