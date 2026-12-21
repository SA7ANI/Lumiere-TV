package com.lumiere.tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * In-app YouTube trailer player using an embedded HTML5 WebView with TV D-pad controls
 * (OK/Play-Pause, Left/Right seek, Back to return to Lumiere, and automatic external fallback
 * if a studio restricts embedding).
 */
public class TrailerActivity extends Activity {
    static final String EXTRA_KEY = "youtube_key";

    private WebView webView;
    private String youtubeKey;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        U.init(this);
        V.init(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        youtubeKey = getIntent().getStringExtra(EXTRA_KEY);
        if (TextUtils.isEmpty(youtubeKey) || !youtubeKey.matches("[A-Za-z0-9_-]{6,20}")) {
            finish();
            return;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        webView = new WebView(this);
        webView.setBackgroundColor(Color.BLACK);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient());
        webView.addJavascriptInterface(new Bridge(), "LumiereTrailer");
        root.addView(webView, new FrameLayout.LayoutParams(U.MATCH, U.MATCH));

        setContentView(root);

        String html = "<!DOCTYPE html><html><head>"
                + "<meta name='viewport' content='width=device-width,initial-scale=1.0'>"
                + "<style>html,body,#player{margin:0;padding:0;width:100%;height:100%;background:#000;overflow:hidden;}</style>"
                + "</head><body><div id='player'></div>"
                + "<script src='https://www.youtube.com/iframe_api'></script>"
                + "<script>"
                + "var player;"
                + "function onYouTubeIframeAPIReady(){"
                + "  player=new YT.Player('player',{"
                + "    width:'100%',height:'100%',videoId:'" + youtubeKey + "',"
                + "    playerVars:{autoplay:1,playsinline:1,rel:0,modestbranding:1,iv_load_policy:3,controls:1,origin:'https://sa7ani.github.io'},"
                + "    events:{"
                + "      onReady:function(e){try{e.target.playVideo();}catch(x){}},"
                + "      onStateChange:function(e){if(e.data===0)LumiereTrailer.onEnded();},"
                + "      onError:function(e){LumiereTrailer.onError(e.data);}"
                + "    }"
                + "  });"
                + "}"
                + "function togglePlay(){if(!player||!player.getPlayerState)return;"
                + "  var s=player.getPlayerState();"
                + "  if(s===1)player.pauseVideo();else player.playVideo();}"
                + "function seekBy(d){if(!player||!player.getCurrentTime)return;"
                + "  player.seekTo(Math.max(0,player.getCurrentTime()+d),true);}"
                + "</script></body></html>";
        webView.loadDataWithBaseURL("https://sa7ani.github.io", html, "text/html", "utf-8", null);
    }

    private void fallbackExternal() {
        if (isFinishing() || isDestroyed()) return;
        Streaming.openTrailerExternal(this, youtubeKey);
        finish();
    }

    private final class Bridge {
        private boolean triedWatchPage;

        @JavascriptInterface public void onEnded() {
            U.MAIN.post(() -> { if (!isFinishing()) finish(); });
        }
        @JavascriptInterface public void onError(int code) {
            U.MAIN.post(() -> {
                if (isFinishing() || isDestroyed() || webView == null) return;
                if (!triedWatchPage) {
                    triedWatchPage = true;
                    webView.loadUrl("https://m.youtube.com/watch?v=" + youtubeKey);
                } else if (code == 101 || code == 150 || code == 152 || code == 153) {
                    Toast.makeText(TrailerActivity.this, "Opening in YouTube app\u2026", Toast.LENGTH_SHORT).show();
                    fallbackExternal();
                }
            });
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (U.isNetflixButton(e)) return true;
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            int code = e.getKeyCode();
            if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE) {
                finish();
                return true;
            }
            if (code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY || code == KeyEvent.KEYCODE_MEDIA_PAUSE) {
                if (webView != null) webView.evaluateJavascript("togglePlay()", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER) {
                if (webView != null) webView.evaluateJavascript("togglePlay()", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (webView != null) webView.evaluateJavascript("seekBy(-10)", null);
                return true;
            }
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (webView != null) webView.evaluateJavascript("seekBy(10)", null);
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    @Override protected void onPause() {
        super.onPause();
        if (webView != null) webView.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override protected void onDestroy() {
        if (webView != null) {
            webView.loadUrl("about:blank");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
