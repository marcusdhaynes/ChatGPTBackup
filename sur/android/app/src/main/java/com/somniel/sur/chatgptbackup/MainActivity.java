package com.somniel.sur.chatgptbackup;
// Offline-compatible candidate. Network updater held until explicit network scope authorization.
// Blob export remains a separate acceptance gate.
import android.app.Activity; import android.content.Intent; import android.content.res.Configuration;
import android.net.Uri; import android.os.*; import android.webkit.*;
import java.io.*; import java.util.*;
public class MainActivity extends Activity {
  private WebView web; private SurUpdater sur; private final Handler h=new Handler(Looper.getMainLooper());
  private ValueCallback<Uri[]> picker;
  private boolean healthScheduled;
  @Override protected void onCreate(Bundle b){ super.onCreate(b);
    sur=new SurUpdater(this); sur.onBoot();
    web=new WebView(this);
    android.widget.FrameLayout root=new android.widget.FrameLayout(this);
    root.addView(web); setContentView(root);
    root.setOnApplyWindowInsetsListener((v,insets)->{
      if(android.os.Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()); v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}
      else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
      return insets;
    });
    WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    s.setAllowFileAccess(false); s.setAllowContentAccess(true); s.setBlockNetworkLoads(true); s.setJavaScriptCanOpenWindowsAutomatically(false); s.setSupportMultipleWindows(false); s.setMediaPlaybackRequiresUserGesture(false);
    web.setWebChromeClient(new WebChromeClient(){
      @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> cb,FileChooserParams p){
        if(v.getUrl()==null||!local(Uri.parse(v.getUrl())))return false;
        if(picker!=null)picker.onReceiveValue(null); picker=cb;
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).putExtra(Intent.EXTRA_LOCAL_ONLY,true);
        try{ startActivityForResult(pick,42); return true; }
        catch(RuntimeException e){ picker=null; cb.onReceiveValue(null); return true; } }
      @Override public void onPermissionRequest(final PermissionRequest r){
        runOnUiThread(r::deny); } });
    web.setWebViewClient(new WebViewClient(){
      @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest r){return !local(r.getUrl())||!"/index.html".equals(r.getUrl().getPath());}
      @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest r){
        if(!local(r.getUrl())||!"GET".equals(r.getMethod()))return new WebResourceResponse("text/plain",null,403,"Blocked",Collections.emptyMap(),new ByteArrayInputStream(new byte[0]));
        String path=r.getUrl().getPath(); if(path==null||path.equals("/")) path="/index.html";
        if(path.endsWith("/sw.js")) return resp("text/javascript",new ByteArrayInputStream(new byte[0]));
        File slot=sur.activeSlot();
        try{ if(slot!=null){ File f=new File(slot,path.substring(1));
            if(f.getCanonicalPath().startsWith(slot.getCanonicalPath()+File.separator)&&f.isFile())
              return resp(mime(path),new FileInputStream(f));
            return new WebResourceResponse("text/plain",null,404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0])); }
          return resp(mime(path),getAssets().open("www"+path));
        }catch(Exception e){ return new WebResourceResponse("text/plain",null,404,"Not Found",Collections.emptyMap(),new ByteArrayInputStream(new byte[0])); } }
      @Override public void onPageFinished(WebView v,String u){ if(sur.provisional()&&u.startsWith("https://archive.android.local/")) scheduleHealth(); }
    });
    boolean tv=(getResources().getConfiguration().uiMode&Configuration.UI_MODE_TYPE_MASK)==Configuration.UI_MODE_TYPE_TELEVISION;
    web.loadUrl("https://archive.android.local/index.html"+(tv?"?sur-tv=1":""));
    /* Native remote checks intentionally held in an offline APK. */ }
  @Override protected void onActivityResult(int q,int c,Intent d){ super.onActivityResult(q,c,d);
    if(q==42&&picker!=null){ ValueCallback<Uri[]> cb=picker; picker=null; Uri[] values=WebChromeClient.FileChooserParams.parseResult(c,d);
      if(c==RESULT_OK&&d!=null&&d.getClipData()!=null){values=new Uri[d.getClipData().getItemCount()]; for(int i=0;i<values.length;i++)values[i]=d.getClipData().getItemAt(i).getUri();}
      if(values!=null)for(Uri uri:values)if(uri==null||!"content".equals(uri.getScheme())){values=null;break;} cb.onReceiveValue(values); } }
  private static boolean local(Uri u){return u!=null&&"https".equals(u.getScheme())&&"archive.android.local".equals(u.getHost())&&u.getPort()==-1&&u.getUserInfo()==null;}
  @Override protected void onDestroy(){ if(picker!=null){picker.onReceiveValue(null);picker=null;} h.removeCallbacksAndMessages(null); if(web!=null)web.destroy(); super.onDestroy(); }
  void scheduleHealth(){
    if(healthScheduled||!sur.provisional())return;
    healthScheduled=true;
    h.postDelayed(()->{
      healthScheduled=false;
      if(isDestroyed()||!sur.provisional())return;
      web.evaluateJavascript("(location.origin==='https://archive.android.local'&&document.readyState!=='loading'&&!!document.body&&document.body.children.length>0)",ok->{
        if(isDestroyed()||!sur.provisional())return;
        if("true".equals(ok))sur.healthOk();else{web.stopLoading();sur.rollback();web.reload();}
      });
    },Math.min(sur.healthTimeoutMs(),8000));
  }
  @Override protected void onResume(){ super.onResume(); }
  static WebResourceResponse resp(String m,InputStream in){ return new WebResourceResponse(m,"utf-8",200,"OK",Collections.singletonMap("X-Content-Type-Options","nosniff"),in); }
  static String mime(String p){ String x=p.toLowerCase();
    if(x.endsWith(".html"))return"text/html"; if(x.endsWith(".js")||x.endsWith(".mjs"))return"text/javascript";
    if(x.endsWith(".css"))return"text/css"; if(x.endsWith(".json")||x.endsWith(".webmanifest"))return"application/json";
    if(x.endsWith(".wasm"))return"application/wasm"; if(x.endsWith(".svg"))return"image/svg+xml";
    if(x.endsWith(".png"))return"image/png"; if(x.endsWith(".jpg")||x.endsWith(".jpeg"))return"image/jpeg";
    if(x.endsWith(".webp"))return"image/webp"; if(x.endsWith(".ico"))return"image/x-icon";
    if(x.endsWith(".woff2"))return"font/woff2"; if(x.endsWith(".txt"))return"text/plain";
    return"application/octet-stream"; }
}
