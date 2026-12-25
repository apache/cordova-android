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

import android.graphics.Bitmap;
import android.os.Bundle;
import android.webkit.WebView;

import org.apache.cordova.CordovaActivity;
import org.apache.cordova.CordovaWebView;
import org.apache.cordova.engine.SystemWebViewClient;
import org.apache.cordova.engine.SystemWebViewEngine;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RunnableFuture;

/**
 * The purpose of this activity is to allow the test framework to manipulate the start url, which
 * is normally locked down by CordovaActivity to standard users who aren't editing their Java code.
 */

public class TestActivity extends CordovaActivity {

    public final ArrayBlockingQueue<String> onReceivedErrorUrl = new ArrayBlockingQueue<String>(500);

    public final ArrayBlockingQueue<String> onPageFinishedUrl = new ArrayBlockingQueue<String>(500);


    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // enable Cordova apps to be started in the background
        Bundle extras = getIntent().getExtras();
        if (extras != null) {
            if (extras.getBoolean("cdvStartInBackground", false)) {
                moveTaskToBack(true);
            }
            launchUrl = extras.getString("startUrl", "index.html");
        }

        // Set by <content src="index.html" /> in config.xml
        if (extras != null && extras.getBoolean("delayFirstPageStart", false)) {
            init();
            // Reproduce older WebViews running cordova.js before onPageStarted.
            WebView view = (WebView) appView.getView();
            view.setWebViewClient(new SystemWebViewClient((SystemWebViewEngine) appView.getEngine()) {
                private boolean delayed = true;

                @Override
                public void onPageStarted(WebView view, String url, Bitmap favicon) {
                    if (!delayed) {
                        super.onPageStarted(view, url, favicon);
                    }
                }

                @Override
                public void onPageFinished(WebView view, String url) {
                    if (delayed) {
                        delayed = false;
                        super.onPageStarted(view, url, null);
                    }
                    super.onPageFinished(view, url);
                }
            });
        }
        loadUrl(launchUrl);
    }

    @Override
    public void onReceivedError(int errorCode, String description, String failingUrl) {
        onReceivedErrorUrl.offer(failingUrl);
        super.onReceivedError(errorCode, description, failingUrl);
    }

    @Override
    public Object onMessage(String id, Object data) {
        if ("onPageFinished".equals(id)) {
            onPageFinishedUrl.add((String) data);
        }
        return super.onMessage(id, data);
    }

    public CordovaWebView getWebInterface() { return this.appView; }

}
