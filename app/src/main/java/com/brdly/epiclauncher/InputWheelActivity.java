package com.brdly.epiclauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.widget.Toast;
import java.util.*;

public final class InputWheelActivity extends Activity {
    public static volatile boolean isOpen = false;
    private InputWheelView wheel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        wheel = new InputWheelView(this);
        setContentView(wheel);
        wheel.setOptions(loadInputs());
    }

    @Override
    protected void onResume() {
        super.onResume();
        isOpen = true;
    }

    @Override
    protected void onPause() {
        super.onPause();
        isOpen = false;
    }

    private List<InputWheelView.InputOption> loadInputs() {
        List<InputWheelView.InputOption> out = new ArrayList<>();
        TvInputManager tim = (TvInputManager) getSystemService(Context.TV_INPUT_SERVICE);
        if (tim != null) {
            List<TvInputInfo> list = tim.getTvInputList();
            if (list != null) {
                int hdmiCount = 1;
                for (TvInputInfo info : list) {
                    if (!info.isPassthroughInput()) continue;
                    if (info.getParentId() != null) continue;
                    CharSequence raw = info.loadLabel(this);
                    String label = raw != null ? raw.toString().trim() : "";
                    if (label.isEmpty()) {
                        if (info.getType() == TvInputInfo.TYPE_HDMI) label = "HDMI " + (hdmiCount++);
                        else if (info.getType() == TvInputInfo.TYPE_COMPOSITE) label = "AV";
                        else label = "TV";
                    }
                    int state = tim.getInputState(info.getId());
                    boolean connected = (state == TvInputManager.INPUT_STATE_CONNECTED);
                    out.add(new InputWheelView.InputOption(info.getId(), label, connected));
                }
            }
        }
        Collections.sort(out, (a, b) -> {
            int pa = priority(a.label);
            int pb = priority(b.label);
            if (pa != pb) return Integer.compare(pa, pb);
            return a.label.compareToIgnoreCase(b.label);
        });
        if (out.isEmpty()) {
            out.add(new InputWheelView.InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW4", "HDMI 1", true));
            out.add(new InputWheelView.InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW5", "HDMI 2", false));
            out.add(new InputWheelView.InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW6", "HDMI 3", false));
            out.add(new InputWheelView.InputOption("com.mediatek.tvinput/.composite.CompositeInputService/HW1", "AV", false));
        }
        return out;
    }

    private int priority(String label) {
        String u = label.toUpperCase(Locale.US);
        if (u.contains("HDMI")) return 0;
        if (u.contains("AV") || u.contains("COMP")) return 1;
        return 2;
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (event.getAction() == KeyEvent.ACTION_DOWN) {
            int code = event.getKeyCode();
            if (code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_LEFT) {
                wheel.move(-1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_RIGHT
                    || code == KeyEvent.KEYCODE_TV_INPUT || code == KeyEvent.KEYCODE_TV
                    || event.getScanCode() == 378) {
                wheel.move(1);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                switchToSelected();
                return true;
            }
            if (code == KeyEvent.KEYCODE_BACK) {
                finish();
                overridePendingTransition(0, 0);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void switchToSelected() {
        InputWheelView.InputOption opt = wheel.getSelected();
        if (opt == null) {
            finish();
            return;
        }
        try {
            Uri uri = TvContract.buildChannelUriForPassthroughInput(opt.id);
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, "No se pudo cambiar a " + opt.label, Toast.LENGTH_SHORT).show();
        }
        finish();
        overridePendingTransition(0, 0);
    }
}
