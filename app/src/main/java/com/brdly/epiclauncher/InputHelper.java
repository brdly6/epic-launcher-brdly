package com.brdly.epiclauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.tv.TvContract;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.net.Uri;
import android.widget.Toast;
import java.util.*;

public final class InputHelper {
    public static final String ID_HOME = "__EPIC_HOME__";
    public static final String ID_LIVE_TV = "__LIVE_TV__";

    public static final class InputOption {
        public final String targetId;
        public final String label;
        public final String deviceName;
        public final boolean connected;

        public InputOption(String targetId, String label, String deviceName, boolean connected) {
            this.targetId = targetId;
            this.label = label;
            this.deviceName = deviceName;
            this.connected = connected;
        }
    }

    public static List<InputOption> loadInputs(Context ctx) {
        List<InputOption> hdmis = new ArrayList<>();
        List<InputOption> others = new ArrayList<>();
        TvInputManager tim = (TvInputManager) ctx.getSystemService(Context.TV_INPUT_SERVICE);
        boolean hasArcAudio = detectArc(ctx);

        if (tim != null) {
            List<TvInputInfo> all = tim.getTvInputList();
            if (all != null) {
                Map<String, TvInputInfo> cecByParent = new HashMap<>();
                for (TvInputInfo info : all) {
                    if (info.getParentId() != null) {
                        cecByParent.put(info.getParentId(), info);
                    }
                }

                int hdmiNum = 1;
                for (TvInputInfo info : all) {
                    if (!info.isPassthroughInput()) continue;
                    if (info.getParentId() != null) continue;

                    String baseLabel = readLabel(ctx, info);
                    if (baseLabel.isEmpty()) {
                        if (info.getType() == TvInputInfo.TYPE_HDMI) baseLabel = "HDMI " + (hdmiNum++);
                        else if (info.getType() == TvInputInfo.TYPE_COMPOSITE) baseLabel = "Compuesto";
                        else baseLabel = "TV";
                    }

                    String targetId = info.getId();
                    String device = "";
                    int state = tim.getInputState(info.getId());
                    boolean connected = (state == TvInputManager.INPUT_STATE_CONNECTED);

                    TvInputInfo child = cecByParent.get(info.getId());
                    if (child != null) {
                        String childLabel = readLabel(ctx, child);
                        if (!childLabel.isEmpty() && !childLabel.equalsIgnoreCase(baseLabel)) {
                            device = childLabel;
                            targetId = child.getId();
                            connected = true;
                        }
                    }

                    if (device.isEmpty() && hasArcAudio && baseLabel.toUpperCase(Locale.US).contains("HDMI 1")) {
                        device = "ARC";
                        connected = true;
                    }

                    InputOption opt = new InputOption(targetId, baseLabel, device, connected);
                    if (info.getType() == TvInputInfo.TYPE_HDMI || baseLabel.toUpperCase(Locale.US).contains("HDMI")) {
                        hdmis.add(opt);
                    } else {
                        others.add(opt);
                    }
                }
            }
        }

        Collections.sort(hdmis, (a, b) -> a.label.compareToIgnoreCase(b.label));
        Collections.sort(others, (a, b) -> a.label.compareToIgnoreCase(b.label));

        if (hdmis.isEmpty() && others.isEmpty()) {
            hdmis.add(new InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW4", "HDMI 1", hasArcAudio ? "ARC" : "", true));
            hdmis.add(new InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW5", "HDMI 2", "", false));
            hdmis.add(new InputOption("com.mediatek.tvinput/.hdmi.HDMIInputService/HW6", "HDMI 3", "", false));
            others.add(new InputOption("com.mediatek.tvinput/.composite.CompositeInputService/HW1", "Compuesto", "", false));
        }

        List<InputOption> out = new ArrayList<>();
        out.addAll(hdmis);
        out.add(new InputOption(ID_HOME, "TV Home", "Inicio", true));
        out.addAll(others);
        out.add(new InputOption(ID_LIVE_TV, "TV por Cable", "Señal en directo", true));
        return out;
    }

    private static String readLabel(Context ctx, TvInputInfo info) {
        CharSequence custom = info.loadCustomLabel(ctx);
        if (custom != null && !custom.toString().trim().isEmpty()) return custom.toString().trim();
        CharSequence def = info.loadLabel(ctx);
        return def != null ? def.toString().trim() : "";
    }

    private static boolean detectArc(Context ctx) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return false;
            AudioDeviceInfo[] devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            for (AudioDeviceInfo d : devs) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_HDMI_ARC || t == 29) return true;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    public static void switchTo(Context ctx, InputOption opt) {
        if (opt == null) return;
        try {
            if (ID_HOME.equals(opt.targetId)) {
                Intent i = new Intent(ctx, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                ctx.startActivity(i);
                return;
            }
            if (ID_LIVE_TV.equals(opt.targetId)) {
                Intent tv = new Intent(Intent.ACTION_MAIN);
                tv.setComponent(new ComponentName("com.mediatek.wwtv.tvcenter", "com.mediatek.wwtv.tvcenter.nav.TurnkeyUiMainActivity"));
                tv.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(tv);
                return;
            }
            Uri uri = TvContract.buildChannelUriForPassthroughInput(opt.targetId);
            Intent intent = new Intent(Intent.ACTION_VIEW, uri);
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(ctx, "No se pudo cambiar a " + opt.label, Toast.LENGTH_SHORT).show();
        }
    }
}
