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

package org.apache.cordova;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.os.Build;
import android.view.View;
import android.view.ViewParent;
import android.view.Window;
import android.widget.FrameLayout;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.view.WindowInsetsControllerCompat;

import org.json.JSONArray;
import org.json.JSONException;

/**
 * Applies Cordova preferences from {@code config.xml} to Android's status and
 * navigation bars and handles requests from the built-in {@code window.statusbar}
 * JavaScript API.
 *
 * <p>When Android enforces edge-to-edge, the status bar is transparent. Android
 * draws the clock and icons, and the app draws the content behind them. To let
 * apps give that area a different color from the WebView, {@link CordovaActivity#createViews()}
 * creates a separate status bar background view. The activity sizes it to the
 * space reserved above the WebView using the top window inset.
 *
 * <p>The {@code AndroidEdgeToEdge} preference controls how Cordova lays out the
 * WebView within the window. Android can enforce edge-to-edge for the window
 * even when this preference is disabled. When enabled, Cordova extends the
 * WebView behind the status bar and gives the background view zero height.
 *
 * <p>This plugin works with that view and the Android window to:
 * <ul>
 *   <li>Show or hide the Android status bar in response to {@code window.statusbar.visible}
 *       and match the background view's visibility to it when the view is present.</li>
 *   <li>Apply the {@code StatusBarBackgroundColor} preference to the background view.
 *       {@code window.statusbar.setBackgroundColor()} overrides this preference.</li>
 *   <li>Use the {@code BackgroundColor} preference to set the activity's content view background
 *       and request a navigation bar color where Android supports it.</li>
 *   <li>Request light or dark icons for each bar based on its background color,
 *       even when the status bar background view has zero height.</li>
 * </ul>
 * Colors and icon contrast are reapplied on resume, on configuration changes
 * and when {@link SplashScreenPlugin} sends {@link #MESSAGE_UPDATE_SYSTEM_BARS}.
 */
public class SystemBarPlugin extends CordovaPlugin {
    static final String PLUGIN_NAME = "SystemBarPlugin";
    static final String STATUS_BAR_BACKGROUND_VIEW_TAG = "statusBarView";

    /**
     * Message ID used by {@link SplashScreenPlugin} to request that system bar
     * colors and icon contrast be reapplied for the app theme. Since
     * {@link #onResume(boolean)} can run before the splash screen fades out,
     * the plugin sends this message when the fade ends, or during setup if
     * fading is disabled.
     */
    static final String MESSAGE_UPDATE_SYSTEM_BARS = "updateSystemBars";

    private Context context;
    private Resources resources;

    /**
     * Cached ID of the app's default background resource {@code R.color.cdv_background_color},
     * or {@code 0} if the resource is missing. Light and dark variants share the same ID,
     * so {@link #getDefaultCordovaAppBackgroundColor()} resolves the color for the current mode
     * on each call.
     */
    private int appBackgroundColorResId;

    private boolean androidEdgeToEdgePreference;
    private Integer statusBarBackgroundColorOverride;

    @Override
    protected void pluginInitialize() {
        context = cordova.getContext();
        resources = context.getResources();
        appBackgroundColorResId = findAppBackgroundColorResourceId();
        androidEdgeToEdgePreference = preferences.getBoolean("AndroidEdgeToEdge", false);
    }

    /**
     * The Cordova Android project template provides {@code cdv_background_color}
     * in the app's resources. CordovaLib must look it up by name because its own
     * {@code R} class does not include app resources.
     *
     * @return the resource ID for the app's default background, or {@code 0} if absent
     */
    @SuppressLint("DiscouragedApi")
    private int findAppBackgroundColorResourceId() {
        return resources.getIdentifier("cdv_background_color", "color", context.getPackageName());
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        cordova.getActivity().runOnUiThread(this::updateSystemBars);
    }

    @Override
    public void onResume(boolean multitasking) {
        super.onResume(multitasking);
        cordova.getActivity().runOnUiThread(this::updateSystemBars);
    }

    /**
     * Handles {@link #MESSAGE_UPDATE_SYSTEM_BARS} from {@link SplashScreenPlugin}
     * by scheduling {@link #updateSystemBars()} on the UI thread.
     */
    @Override
    public Object onMessage(String id, Object data) {
        if (MESSAGE_UPDATE_SYSTEM_BARS.equals(id)) {
            cordova.getActivity().runOnUiThread(this::updateSystemBars);
        }
        return null;
    }

    @Override
    public boolean execute(String action, JSONArray args, CallbackContext callbackContext) throws JSONException {
        if ("setStatusBarVisible".equals(action)) {
            boolean visible = args.getBoolean(0);
            cordova.getActivity().runOnUiThread(() -> setStatusBarVisible(visible));
        } else if ("setStatusBarBackgroundColor".equals(action)) {
            cordova.getActivity().runOnUiThread(() -> setStatusBarBackgroundColor(args));
        } else {
            return false;
        }

        callbackContext.success();
        return true;
    }

    /**
     * Shows or hides the Android status bar and Cordova's optional background view.
     * <p>
     * The inset listener in {@link CordovaActivity#createViews()} checks
     * the visibility of both the Android status bar and Cordova's status
     * bar background view when calculating the WebView's top margin.
     */
    private void setStatusBarVisible(boolean visible) {
        // Show or hide the Android status bar
        WindowInsetsControllerCompat insetsController = getInsetsController();

        if (visible) {
            insetsController.show(WindowInsetsCompat.Type.statusBars());
        } else {
            // Configure hidden system bars to appear temporarily on swipe.
            // The configuration BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE applies for
            // the status bar and navigation bar, because there is no other flag available.
            // Swiping down from the top reveals the status bar over the WebView without
            // resizing it. Android hides the bar again after a short timeout.
            //
            // This window-wide setting persists after show(). Leave it untouched at startup
            // and reapply it on each hide request because other plugins can change it.
            // The hide() call below targets only the status bar.
            insetsController.setSystemBarsBehavior(
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            );
            insetsController.hide(WindowInsetsCompat.Type.statusBars());
        }

        // Show or hide Cordova's status bar background view
        View statusBarBackgroundView = getStatusBarBackgroundView();

        if (statusBarBackgroundView != null) {
            statusBarBackgroundView.setVisibility(visible ? View.VISIBLE : View.GONE);
            ViewCompat.requestApplyInsets(getWebViewContainer());
        }
    }

    /**
     * Applies a JavaScript color override that survives subsequent theme updates.
     *
     * @param rgba RGB channels (0–255) followed by optional alpha (0–1, default 1)
     */
    private void setStatusBarBackgroundColor(JSONArray rgba) {
        try {
            int red = rgba.getInt(0);
            int green = rgba.getInt(1);
            int blue = rgba.getInt(2);
            int alpha = Math.round(255 * (float) rgba.optDouble(3, 1.0));
            statusBarBackgroundColorOverride = Color.argb(alpha, red, green, blue);
        } catch (JSONException ignored) {
            // Keep the previous color if any required RGB channel is missing or unreadable.
            return;
        }

        updateStatusBar();
    }

    /**
     * Reapplies colors on resume, on configuration changes and when
     * {@link #onMessage(String, Object)} receives {@link #MESSAGE_UPDATE_SYSTEM_BARS}.
     */
    private void updateSystemBars() {
        updateContentViewBackground();
        updateStatusBar();
        updateNavigationBar();
    }

    private void updateContentViewBackground() {
        View contentView = cordova.getActivity().findViewById(android.R.id.content);
        if (contentView != null) {
            contentView.setBackgroundColor(getAppBackgroundColor());
        }
    }

    /**
     * Updates Cordova's status bar background view, if present, and
     * adjusts the Android status bar icon contrast based on the
     * background color.
     */
    private void updateStatusBar() {
        int statusBarBackgroundColor = getStatusBarBackgroundColor();
        View statusBarBackgroundView = getStatusBarBackgroundView();
        if (statusBarBackgroundView != null) {
            statusBarBackgroundView.setBackgroundColor(statusBarBackgroundColor);
        }

        // Choose light or dark status bar icons based on the background color.
        // This applies also when Cordova's background view is missing or has zero height.
        getInsetsController().setAppearanceLightStatusBars(
            isLightBackground(statusBarBackgroundColor)
        );
    }

    /**
     * Requests the app background color for the Android navigation bar and
     * adjusts the navigation icon contrast accordingly.
     * <p>
     * On API 25 and lower, the navigation bar background is set to black
     * because Android supports dark navigation icons only from API 26 onward.
     * <p>
     * With edge-to-edge enforced on Android 15+ (target SDK 35+), the
     * navigation bar background depends on the navigation mode.
     * <ul>
     *   <li>With gesture navigation, the navigation bar is the area around
     *       the gesture handle at the bottom of the screen. Android ignores
     *       {@link Window#setNavigationBarColor(int)} and draws the handle
     *       over a transparent background, so the app content shows through.</li>
     *   <li>Three-button navigation uses contrast protection by default.
     *       Android draws a scrim with 80% opacity in the requested background
     *       color unless that color is fully transparent.</li>
     * </ul>
     */
    // Keep setNavigationBarColor() despite its deprecation in API 35 because
    // it still affects three-button navigation and sets the bar color on older Android versions.
    @SuppressWarnings("deprecation")
    private void updateNavigationBar() {
        Window window = cordova.getActivity().getWindow();

        // Before API 26, navigation icons are always light and cannot be changed.
        // Use a black background to ensure sufficient contrast.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            window.setNavigationBarColor(Color.BLACK);
            return;
        }

        int appBackgroundColor = getAppBackgroundColor();
        window.setNavigationBarColor(appBackgroundColor);

        // Choose light or dark navigation icons based on the background color.
        // Android's "light" appearance requests dark icons on a light background.
        getInsetsController().setAppearanceLightNavigationBars(
            isLightBackground(appBackgroundColor)
        );
    }

    private WindowInsetsControllerCompat getInsetsController() {
        Window window = cordova.getActivity().getWindow();
        return WindowCompat.getInsetsController(window, window.getDecorView());
    }

    /**
     * For {@link Color#TRANSPARENT}, estimates the brightness of the content
     * behind the bar using {@link #getDefaultCordovaAppBackgroundColor()}.
     */
    private boolean isLightBackground(int color) {
        if (color == Color.TRANSPARENT) {
            color = getDefaultCordovaAppBackgroundColor();
        }

        double red = Color.red(color) / 255.0;
        double green = Color.green(color) / 255.0;
        double blue = Color.blue(color) / 255.0;
        return 0.299 * red + 0.587 * green + 0.114 * blue > 0.5;
    }

    /**
     * Returns the app background color specified by the Cordova {@code BackgroundColor} preference.
     * If the preference is missing or invalid, this method returns {@link Color#TRANSPARENT}
     * when the {@code AndroidEdgeToEdge} preference is enabled and the result of
     * {@link #getDefaultCordovaAppBackgroundColor()} otherwise.
     */
    private int getAppBackgroundColor() {
        int fallbackColor = androidEdgeToEdgePreference
                ? Color.TRANSPARENT
                : getDefaultCordovaAppBackgroundColor();

        try {
            return preferences.getInteger("BackgroundColor", fallbackColor);
        } catch (NumberFormatException e) {
            LOG.e(PLUGIN_NAME, "Invalid BackgroundColor preference.");
            return fallbackColor;
        }
    }

    /**
     * The override set by {@link #setStatusBarBackgroundColor(JSONArray)} takes
     * precedence over the {@code StatusBarBackgroundColor} preference. If the preference
     * is absent, the status bar inherits the result of {@link #getAppBackgroundColor()}.
     * An empty or invalid value falls back to {@link #getDefaultCordovaAppBackgroundColor()},
     * even when the {@code AndroidEdgeToEdge} preference is enabled.
     */
    private int getStatusBarBackgroundColor() {
        // Status bar background color set by JS
        if (statusBarBackgroundColorOverride != null) {
            return statusBarBackgroundColorOverride;
        }

        // Status bar background color set by preference
        String colorPreference = preferences.getString("StatusBarBackgroundColor", null);
        if (colorPreference != null && !colorPreference.isEmpty()) {
            try {
                return Color.parseColor(colorPreference);
            } catch (IllegalArgumentException e) {
                LOG.e(PLUGIN_NAME, "Invalid StatusBarBackgroundColor preference.");
            }
        }

        // TODO: Confirm whether these different fallbacks are intentional. For compatibility,
        // a missing StatusBarBackgroundColor inherits the app background, while an empty
        // or invalid value ignores the BackgroundColor preference and uses Cordova's default.
        return colorPreference == null ? getAppBackgroundColor() : getDefaultCordovaAppBackgroundColor();
    }

    /**
     * Returns the app's default background color for the current light or dark mode.
     * <p>
     * The Cordova Android project template defines {@code cdv_background_color}
     * for all supported Android versions. Android selects the color based on
     * the API level and the current light or dark mode.
     * <ul>
     *   <li>On API 34 and higher, the resource uses Android's light or dark
     *       system background color.</li>
     *   <li>On API 33 and lower, it uses {@code #FAF8FF} in light mode and
     *       {@code #121318} in dark mode.</li>
     * </ul>
     * Native Android apps that embed Cordova may omit this resource. If it is
     * missing, the plugin checks {@link Configuration#uiMode} and uses the
     * same fixed colors on all API levels.
     */
    private int getDefaultCordovaAppBackgroundColor() {
        // cdv_background_color is available
        if (appBackgroundColorResId != 0) {
            return ContextCompat.getColor(context, appBackgroundColorResId);
        }

        // If cdv_background_color is missing, use hardcoded colors on all API levels.
        // These match the light and dark values defined for cdv_background_color in the
        // Cordova Android app template for API 33 and below.
        int nightMode = resources.getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return nightMode == Configuration.UI_MODE_NIGHT_YES ? 0xFF121318 : 0xFFFAF8FF;
    }

    private FrameLayout getWebViewContainer() {
        ViewParent parent = webView.getView().getParent();
        return parent instanceof FrameLayout ? (FrameLayout) parent : null;
    }

    /**
     * Returns the status bar background view, or {@code null} if the layout omits it.
     * {@link CordovaActivity#createViews()} adds this view alongside the WebView.
     */
    private View getStatusBarBackgroundView() {
        FrameLayout webViewContainer = getWebViewContainer();
        return webViewContainer == null ? null
                : webViewContainer.findViewWithTag(STATUS_BAR_BACKGROUND_VIEW_TAG);
    }
}
