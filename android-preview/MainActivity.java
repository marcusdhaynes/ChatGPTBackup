package com.somniel.chatgptbackup.preview;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.Map;
import java.util.HashMap;

public final class MainActivity extends Activity {
  private static final int PICK_ARCHIVE = 1;
  private static final String HOST = "archive.android.local";
  private static final Map<String,String> TYPES = assetTypes();
  private static Map<String,String> assetTypes() {
    Map<String,String> types = new HashMap<>();
    types.put("/index.html","text/html");
    types.put("/app.js","text/javascript");
    types.put("/parser.worker.js","text/javascript");
    types.put("/zip.js","text/javascript");
    types.put("/styles.css","text/css");
    types.put("/icon.svg","image/svg+xml");
    types.put("/manifest.webmanifest","application/manifest+json");
    return Collections.unmodifiableMap(types);
  }
  private ValueCallback<Uri[]> picker;
  private WebView view;

  private static boolean isLocal(Uri url) {
    return "https".equals(url.getScheme()) && HOST.equals(url.getHost()) && url.getPort() == -1 && url.getUserInfo() == null;
  }

  private static WebResourceResponse notFound() {
    return new WebResourceResponse("text/plain","UTF-8",404,"Not found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
  }

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    view = new WebView(this);
    android.widget.FrameLayout root = new android.widget.FrameLayout(this);
    root.addView(view);
    // targetSdk 35 enforces edge-to-edge: keep web content clear of the status/navigation bars.
    root.setOnApplyWindowInsetsListener((v, insets) -> {
        int left, top, right, bottom;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
        android.graphics.Insets bars = insets.getInsets(android.view.WindowInsets.Type.systemBars());
        left = bars.left; top = bars.top; right = bars.right; bottom = bars.bottom;
        } else {
        left = insets.getSystemWindowInsetLeft(); top = insets.getSystemWindowInsetTop();
        right = insets.getSystemWindowInsetRight(); bottom = insets.getSystemWindowInsetBottom();
        }
        v.setPadding(left, top, right, bottom);
        return insets;
    });
    setContentView(root);
    view.getSettings().setJavaScriptEnabled(true);
    view.getSettings().setDomStorageEnabled(true);
    view.getSettings().setAllowFileAccess(false);
    view.getSettings().setAllowContentAccess(true); // Only for Storage Access Framework selections.
    view.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
    view.getSettings().setSupportMultipleWindows(false);
    view.setWebViewClient(new WebViewClient() {
      @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
        return !isLocal(req.getUrl()) || !"/index.html".equals(req.getUrl().getPath());
      }
      @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest req) {
        Uri url = req.getUrl();
        if (!"GET".equals(req.getMethod()) || !isLocal(url) || !TYPES.containsKey(url.getPath())) return notFound();
        String path = url.getPath();
        try {
          return new WebResourceResponse(TYPES.get(path),"UTF-8",200,"OK",
            Collections.singletonMap("X-Content-Type-Options","nosniff"), getAssets().open("archive"+path));
        } catch (IOException ex) { return notFound(); }
      }
    });
    view.setWebChromeClient(new WebChromeClient() {
      @Override public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb, FileChooserParams params) {
        if (picker != null) picker.onReceiveValue(null);
        picker = cb;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE)
          .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        try { startActivityForResult(intent,PICK_ARCHIVE); }
        catch(android.content.ActivityNotFoundException ex) {
          picker=null; cb.onReceiveValue(null);
          Toast.makeText(MainActivity.this,"No document picker available",Toast.LENGTH_SHORT).show();
        }
        return true;
      }
    });
    view.loadUrl("https://"+HOST+"/index.html");
  }

  @Override protected void onActivityResult(int request,int result,Intent data) {
    super.onActivityResult(request,result,data);
    if (request != PICK_ARCHIVE || picker == null) return;
    ValueCallback<Uri[]> cb=picker;
    picker=null;
    Uri[] values=WebChromeClient.FileChooserParams.parseResult(result,data);
    if (result==RESULT_OK && data!=null && data.getClipData()!=null) {
      values=new Uri[data.getClipData().getItemCount()];
      for(int i=0;i<values.length;i++) values[i]=data.getClipData().getItemAt(i).getUri();
    }
    if (values!=null) for(Uri uri:values) {
      if (uri==null || !"content".equals(uri.getScheme())) { values=null; break; }
    }
    cb.onReceiveValue(values);
  }
}
