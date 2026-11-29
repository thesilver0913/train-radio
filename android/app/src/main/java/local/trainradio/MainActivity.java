package local.trainradio;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.PermissionRequest;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.webkit.WebViewAssetLoader;

/** 列車側の画面(assets/www)をWebViewで表示するだけのアプリ。
 *  画面は https://appassets.androidplatform.net/ として端末内から配信する(file:// だとオリジンが null になり、
 *  AudioWorklet の blob:null を読み込めず通話できない)。https扱いなのでマイクも使え、http/wsのサーバーへは混在コンテンツ許可で接続する。 */
public class MainActivity extends Activity {
    private static final String UPDATE_PREFIX = "https://github.com/thesilver0913/train-radio/releases/download/";
    private WebView web;

    /** 画面(update.js)から呼ぶ: バージョン取得と、新しいAPKのダウンロード(ブラウザ) */
    private class AppBridge {
        @JavascriptInterface public String version() {
            try { return getPackageManager().getPackageInfo(getPackageName(), 0).versionName; } catch (Exception e) { return "0.0.0"; }
        }
        @JavascriptInterface public void installUpdate(String url) { runOnUiThread(() -> downloadUpdate(url)); }
        /** 前回までにアプリが異常終了したときの記録(なければ空) */
        @JavascriptInterface public String crashLog() {
            java.io.File f = crashFile(); if (!f.exists()) return "";
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) {
                byte[] b = new byte[(int) Math.min(f.length(), 200_000)]; int n = 0, r;
                while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                return new String(b, 0, n, "UTF-8");
            } catch (Exception e) { return ""; }
        }
        /** ログを共有メニュー(メール・LINEなど)で送る */
        @JavascriptInterface public void shareLog(String text) {
            runOnUiThread(() -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, "列車無線のログ").putExtra(Intent.EXTRA_TEXT, text), "ログを共有")));
        }
    }

    // 「有害なアプリ」判定を避けるため、インストール権限(REQUEST_INSTALL_PACKAGES)は持たない。
    // APKのダウンロードはブラウザに任せ、インストールは利用者がダウンロード完了の通知から行う
    private void downloadUpdate(String url) {
        if (url == null || !url.startsWith(UPDATE_PREFIX) || !url.endsWith(".apk")) { updateFailed("更新ファイルのURLが不正です"); return; }
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { updateFailed("ブラウザを開けません"); }
    }

    private void updateFailed(String msg) {
        web.evaluateJavascript("dispatchEvent(new CustomEvent('updatefail',{detail:" + org.json.JSONObject.quote(msg) + "}))", null);
    }

    private java.io.File crashFile() { return new java.io.File(getFilesDir(), "crash.txt"); }

    /** アプリ(Java側)が異常終了したら、内容を crash.txt に追記してから通常の終了処理に任せる */
    private void recordCrashes() {
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            if (crashFile().length() > 200_000) crashFile().delete();   // 肥大化防止
            try (java.io.FileWriter w = new java.io.FileWriter(crashFile(), true); java.io.PrintWriter pw = new java.io.PrintWriter(w)) {
                pw.println(new java.util.Date() + " [CRASH] " + t.getName());
                e.printStackTrace(pw);
            } catch (Exception ignored) {}
            if (prev != null) prev.uncaughtException(t, e);
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        recordCrashes();
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
        web = new WebView(this);
        setContentView(web);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);                       // 設定の保存(localStorage)
        s.setMediaPlaybackRequiresUserGesture(false);       // 警報・チャイムなどの自動再生
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);
        web.addJavascriptInterface(new AppBridge(), "TrainRadioApp");
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onPermissionRequest(final PermissionRequest request) {
                runOnUiThread(() -> request.grant(request.getResources()));   // マイク
            }
        });
        final WebViewAssetLoader assets = new WebViewAssetLoader.Builder()
                .addPathHandler("/assets/", new WebViewAssetLoader.AssetsPathHandler(this)).build();
        web.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assets.shouldInterceptRequest(request.getUrl());
            }
        });
        web.loadUrl("https://appassets.androidplatform.net/assets/www/index.html");
    }

    @Override
    public void onBackPressed() { /* 通話中の誤操作防止のため戻るボタンは無効 */ }

    @Override
    protected void onDestroy() {
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
