/*
    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

        http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.
*/

package org.apache.cordova.unittests;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;

import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.test.annotation.UiThreadTest;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.ActivityTestRule;

import org.apache.cordova.CallbackContext;
import org.apache.cordova.CordovaInterfaceImpl;
import org.apache.cordova.CordovaPreferences;
import org.apache.cordova.SystemBarPlugin;
import org.json.JSONArray;
import org.json.JSONException;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class SystemBarPluginTest {
    @Rule
    public ActivityTestRule<TestActivity> activityRule = new ActivityTestRule<>(TestActivity.class);

    private final CordovaPreferences preferences = new CordovaPreferences();

    // Use the real window and WebView, but isolate preferences and night mode from the device.
    private SystemBarPlugin createPlugin(int nightMode) {
        TestActivity activity = activityRule.getActivity();
        Configuration config = new Configuration();
        config.uiMode = nightMode;
        Context context = activity.createConfigurationContext(config);
        CordovaInterfaceImpl cordova = new CordovaInterfaceImpl(activity) {
            @Override
            public Context getContext() {
                return context;
            }
        };
        SystemBarPlugin plugin = new SystemBarPlugin();
        plugin.privateInitialize("SystemBarPlugin", cordova, activity.getWebInterface(), preferences);
        plugin.onResume(false);
        return plugin;
    }

    private View content() {
        return activityRule.getActivity().findViewById(android.R.id.content);
    }

    private View statusBarBackgroundView() {
        return content().findViewWithTag("statusBarView");
    }

    private int background(View view) {
        return ((ColorDrawable) view.getBackground()).getColor();
    }

    private WindowInsetsControllerCompat insetsController() {
        Window window = activityRule.getActivity().getWindow();
        return WindowCompat.getInsetsController(window, window.getDecorView());
    }

    private void execute(SystemBarPlugin plugin, String action, JSONArray args) throws JSONException {
        CallbackContext callbackContext = new CallbackContext("INVALID", activityRule.getActivity().getWebInterface());
        assertTrue(plugin.execute(action, args, callbackContext));
        assertTrue(callbackContext.isFinished());
    }

    @Test
    @UiThreadTest
    @SuppressWarnings("deprecation")
    public void statusBarBackgroundInheritsAppColorUntilOverridden() {
        preferences.set("BackgroundColor", "0xFFFFFFFF");
        SystemBarPlugin plugin = createPlugin(Configuration.UI_MODE_NIGHT_NO);
        assertEquals(Color.WHITE, background(content()));
        assertEquals(Color.WHITE, background(statusBarBackgroundView()));
        assertTrue(insetsController().isAppearanceLightStatusBars());

        preferences.set("StatusBarBackgroundColor", "#000000");
        // Use the literal ID so this test catches accidental changes to the message name.
        plugin.onMessage("updateSystemBars", null);
        assertEquals(Color.BLACK, background(statusBarBackgroundView()));
        assertFalse(insetsController().isAppearanceLightStatusBars());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            assertTrue(insetsController().isAppearanceLightNavigationBars());
        } else {
            assertEquals(Color.BLACK, activityRule.getActivity().getWindow().getNavigationBarColor());
        }
    }

    @Test
    @UiThreadTest
    public void transparentBarsUseThemeContrastInBothModes() {
        preferences.set("AndroidEdgeToEdge", true);
        createPlugin(Configuration.UI_MODE_NIGHT_NO);
        assertEquals(Color.TRANSPARENT, background(content()));
        assertEquals(Color.TRANSPARENT, background(statusBarBackgroundView()));
        assertTrue(insetsController().isAppearanceLightStatusBars());

        createPlugin(Configuration.UI_MODE_NIGHT_YES);
        assertEquals(Color.TRANSPARENT, background(statusBarBackgroundView()));
        assertFalse(insetsController().isAppearanceLightStatusBars());
    }

    @Test
    @UiThreadTest
    public void emptyStatusBarBackgroundColorUsesDefaultWhileMissingInheritsAppColor() {
        preferences.set("BackgroundColor", Color.WHITE);
        SystemBarPlugin plugin = createPlugin(Configuration.UI_MODE_NIGHT_YES);
        assertEquals(Color.WHITE, background(statusBarBackgroundView()));

        preferences.set("StatusBarBackgroundColor", "");
        plugin.onResume(false);
        assertEquals(Color.WHITE, background(content()));
        assertEquals(0xFF121318, background(statusBarBackgroundView()));
        assertFalse(insetsController().isAppearanceLightStatusBars());
    }

    @Test
    @UiThreadTest
    public void invalidStatusBarBackgroundColorUsesDefaultInsteadOfAppColor() {
        preferences.set("BackgroundColor", Color.WHITE);
        preferences.set("StatusBarBackgroundColor", "invalid");
        createPlugin(Configuration.UI_MODE_NIGHT_YES);
        assertEquals(Color.WHITE, background(content()));
        assertEquals(0xFF121318, background(statusBarBackgroundView()));
        assertFalse(insetsController().isAppearanceLightStatusBars());
    }

    @Test
    @UiThreadTest
    public void statusBarBackgroundColorOverrideSurvivesInvalidInputAndLifecycleUpdates() throws JSONException {
        preferences.set("StatusBarBackgroundColor", "#FFFFFF");
        SystemBarPlugin plugin = createPlugin(Configuration.UI_MODE_NIGHT_NO);
        execute(plugin, "setStatusBarBackgroundColor", new JSONArray("[10,20,30,0.5]"));
        int expectedColor = Color.argb(128, 10, 20, 30);
        assertEquals(expectedColor, background(statusBarBackgroundView()));
        assertFalse(insetsController().isAppearanceLightStatusBars());

        execute(plugin, "setStatusBarBackgroundColor", new JSONArray("[255,255]"));
        assertEquals(expectedColor, background(statusBarBackgroundView()));
        plugin.onConfigurationChanged(activityRule.getActivity().getResources().getConfiguration());
        plugin.onResume(false);
        assertEquals(expectedColor, background(statusBarBackgroundView()));
    }

    @Test
    @UiThreadTest
    public void statusBarBackgroundViewFollowsStatusBarVisibility() throws JSONException {
        SystemBarPlugin plugin = createPlugin(Configuration.UI_MODE_NIGHT_NO);
        execute(plugin, "setStatusBarVisible", new JSONArray().put(false));
        assertEquals(View.GONE, statusBarBackgroundView().getVisibility());
        execute(plugin, "setStatusBarVisible", new JSONArray().put(true));
        assertEquals(View.VISIBLE, statusBarBackgroundView().getVisibility());
    }
}
