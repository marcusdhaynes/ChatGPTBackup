package com.somniel.sur.chatgptbackup;
// Thin SUR container derived from CI-green Pheme; ADDED file chooser + media
// permission grant (Pheme had neither). blob: downloads NOT bridged - see README gate.
import android.app.Activity; import android.content.Intent; import android.content.res.Configuration;
import android.net.Uri; import android.os.*; import android.webkit.*;
import java.io.*; import java.util.*;
public class MainActivity extends Activity {
  private WebView web; private SurUpdater sur; private final Handler h=new Handler(Looper.getMainLooper());
  private ValueCallback<Uri[]> picker;
  private boolean healthScheduled;
  @Override protected void onCreate(Bundle b){ super.onCreate(b);
    sur=new SurUpdater(this); sur.onBoot();
    web=new WebView(this); setContentView(web);
    WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    s.setAllowFileAccess(false); s.setAllowContentAccess(false); s.setMediaPlaybackRequiresUserGesture(false);
    web.setWebChromeClient(new WebChromeClient(){
      @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){
        if(picker!=null)picker.onReceiveValue(null); picker=cb;
        try{ startActivityForResult(p.createIntent(),42); return true; }
        catch(Exception e){ picker=null; return false; } }
      @Override public void onPermissionRequest(final PermissionRequest r){
        runOnUiThread(()->r.grant(r.getResources())); } });
    web.setWebViewClient(new WebViewClient(){
      @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
        if(!"chatgptbackup.sur".equals(r.getUrl().getHost())) return null; // APIs = real network
        String path=r.getUrl().getPath(); if(path==null||path.equals("/")) path="/index.html";
        if(path.endsWith("/sw.js")) return resp("text/javascript",new ByteArrayInputStream(new byte[0]));
        File slot=sur.activeSlot();
        try{ if(slot!=null){ File f=new File(slot,path.substring(1));
            if(f.getCanonicalPath().startsWith(slot.getCanonicalPath()+File.separator)&&f.isFile())
              return resp(mime(path),new FileInputStream(f));
            return new WebResourceResponse("text/plain",null,404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0])); }
          return resp(mime(path),getAssets().open("www"+path));
        }catch(Exception e){ return new WebResourceResponse("text/plain",null,404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0])); } }
      @Override public void onPageFinished(WebView v,String u){ if(sur.provisional()&&u.startsWith("https://chatgptbackup.sur/")) scheduleHealth(); }
    });
    boolean tv=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;
    web.loadUrl("https://chatgptbackup.sur/index.html"+(tv?"?sur-tv=1":""));
    sur.checkAsync(); }
  @Override protected void onActivityResult(int q,int c,Intent d){ super.onActivityResult(q,c,d);
    if(q==42&&picker!=null){ picker.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(c,d)); picker=null; } }
  void scheduleHealth(){
    if(healthScheduled||!sur.provisional())return;
    healthScheduled=true;
    h.postDelayed(()->{
      healthScheduled=false;
      if(isDestroyed()||!sur.provisional())return;
      web.evaluateJavascript("(location.origin==='https://chatgptbackup.sur'&&document.readyState!=='loading'&&!!document.body&&document.body.children.length>0)",ok->{
        if(isDestroyed()||!sur.provisional())return;
        if("true".equals(ok))sur.healthOk();else{web.stopLoading();sur.rollback();web.reload();}
      });
    },Math.min(sur.healthTimeoutMs(),8000));
  }
  @Override protected void onResume(){ super.onResume(); if(sur!=null) sur.checkAsync(); }
  static WebResourceResponse resp(String m,InputStream in){ return new WebResourceResponse(m,"utf-8",in); }
  static String mime(String p){ String x=p.toLowerCase();
    if(x.endsWith(".html"))return"text/html"; if(x.endsWith(".js")||x.endsWith(".mjs"))return"text/javascript";
    if(x.endsWith(".css"))return"text/css"; if(x.endsWith(".json")||x.endsWith(".webmanifest"))return"application/json";
    if(x.endsWith(".wasm"))return"application/wasm"; if(x.endsWith(".svg"))return"image/svg+xml";
    if(x.endsWith(".png"))return"image/png"; if(x.endsWith(".jpg")||x.endsWith(".jpeg"))return"image/jpeg";
    if(x.endsWith(".webp"))return"image/webp"; if(x.endsWith(".ico"))return"image/x-icon";
    if(x.endsWith(".woff2"))return"font/woff2"; if(x.endsWith(".txt"))return"text/plain";
    return"application/octet-stream"; }
}
