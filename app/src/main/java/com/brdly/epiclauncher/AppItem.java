package com.brdly.epiclauncher;

public final class AppItem {
    public final String packageName;
    public final String label;
    public final String activityName;
    public final int accentColor;
    public long lastOpened;
    public boolean pinned;

    public AppItem(String packageName, String label, String activityName, int accentColor, long lastOpened, boolean pinned) {
        this.packageName = packageName;
        this.label = label;
        this.activityName = activityName;
        this.accentColor = accentColor;
        this.lastOpened = lastOpened;
        this.pinned = pinned;
    }
}
