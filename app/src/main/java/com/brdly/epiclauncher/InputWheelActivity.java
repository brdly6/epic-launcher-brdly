package com.brdly.epiclauncher;

import android.app.Activity;
import android.os.Bundle;

public final class InputWheelActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        InputWheelView wheel = new InputWheelView(this);
        wheel.setOptions(InputHelper.loadInputs(this));
        wheel.setListener(new InputWheelView.Listener() {
            @Override
            public void onSelect(InputHelper.InputOption opt) {
                InputHelper.switchTo(InputWheelActivity.this, opt);
                finish();
                overridePendingTransition(0, 0);
            }
            @Override
            public void onDismiss() {
                finish();
                overridePendingTransition(0, 0);
            }
        });
        setContentView(wheel);
        wheel.requestFocus();
    }
}
