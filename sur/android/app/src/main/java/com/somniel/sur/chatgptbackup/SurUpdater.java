package com.somniel.sur.chatgptbackup;
// SUR schema-2 updater (fresh, 2026-12-21). Five reconciled edits applied:
// stable.json URL; files[]+blobBaseUrl; NO manual Accept-Encoding (HttpURLConnection
// auto-gzip only when header left alone); persisted buildNumber+installId;
// health timeout from manifest. Plus persisted backoff + bundled releaseId stamp.
// Signature-before-trust, ECDSA P-256 DER, delta objects, provisional boot,
// rollback+quarantine. No service/timer/wakelock: launch/resume only. UNCOMPILED here.
import android.content.*;
import android.net.*;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;

public final class SurUpdater {
  static final String MANIFEST_URL = "https://marcusdhaynes.github.io/ChatGPTBackup/sur/stable.json"; // parent: live-confirm
  static final String KEY_ID = "somniel-sur-2026-1";
  static final String PUBLIC_KEY_B64 = "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEA0fCB3qZud+CflzAu+VH17+TOp1UrrFOyNGmkoZ/ItM9VtG+VlQ0r2mcIgtsjUJslwfSAM+UXjkCVZmDCjR/wA==";
  static final long THROTTLE = 6L*3600_000, METERED_MAX = 2L<<20, HARD_MAX = 25L<<20;
  private final Context ctx; private final SharedPreferences p; private final File root;
  private static final Object STATE_LOCK=new Object();
  private static final java.util.concurrent.atomic.AtomicBoolean CHECKING=new java.util.concurrent.atomic.AtomicBoolean();
  private static final class BootSlot {
    final String id; final File directory; final boolean provisional;
    BootSlot(String id,File directory,boolean provisional){this.id=id;this.directory=directory;this.provisional=provisional;}
  }
  private volatile BootSlot boot=new BootSlot("",null,false);
  public SurUpdater(Context c){ ctx=c.getApplicationContext(); p=ctx.getSharedPreferences("sur",0);
    root=new File(ctx.getFilesDir(),"sur"); new File(root,"objects").mkdirs(); new File(root,"slots").mkdirs();
    synchronized(STATE_LOCK){
      if(!p.contains("installId"))p.edit().putString("installId",UUID.randomUUID().toString())
        .putString("current",BuildConfig.BUNDLED_RELEASE_ID).putInt("buildNumber",BuildConfig.BUNDLED_BUILD).commit();
      boot=confirmedSlot();
    }
  }
  private File completeSlot(String id){
    if(!safeId(id))return null; File s=new File(new File(root,"slots"),id);
    return new File(s,".complete").isFile()?s:null;
  }
  static boolean safeId(String id){return id!=null&&id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")&&!id.contains("..");}
  private BootSlot confirmedSlot(){String id=p.getString("current","");return new BootSlot(id,completeSlot(id),false);}
  // The current WebView is pinned to one source for its entire boot. A background check never changes it.
  public File activeSlot(){return boot.directory;}
  public long healthTimeoutMs(){return p.getLong("healthTimeoutMs",8000);}
  public boolean provisional(){return boot.provisional;}
  private boolean matchesBoot(BootSlot b){
    return b.provisional&&b.id.equals(p.getString("provisional",""))&&p.getBoolean("provisionalBooted",false);
  }
  private void discardPending(String bad){
    Set<String> q=new HashSet<>(p.getStringSet("quarantine",Collections.emptySet()));
    if(!bad.isEmpty())q.add(bad);
    p.edit().putStringSet("quarantine",q).remove("provisional").remove("provisionalBooted")
      .remove("pendingBuild").remove("etag").commit();
  }
  /** Boot snapshot only. A staged update becomes eligible on the next boot. */
  public void onBoot(){synchronized(STATE_LOCK){
    boot=confirmedSlot();
    String pending=p.getString("provisional","");
    if(pending.isEmpty())return;
    File slot=completeSlot(pending);
    if(p.getBoolean("provisionalBooted",false)||slot==null){discardPending(pending);return;}
    if(p.edit().putBoolean("provisionalBooted",true).commit())boot=new BootSlot(pending,slot,true);
  }}
  public void healthOk(){synchronized(STATE_LOCK){
    BootSlot b=boot; if(!matchesBoot(b))return;
    if(p.edit().putString("current",b.id).putInt("buildNumber",p.getInt("pendingBuild",0))
      .remove("provisional").remove("provisionalBooted").remove("pendingBuild").commit())
      boot=new BootSlot(b.id,b.directory,false);
  }}
  public void rollback(){synchronized(STATE_LOCK){
    BootSlot b=boot; if(!matchesBoot(b))return;
    discardPending(b.id); boot=confirmedSlot();
  }}
  public void checkAsync(){
    if(!CHECKING.compareAndSet(false,true))return;
    new Thread(()->{try{checkOnce();}catch(Exception e){fail();}finally{CHECKING.set(false);}},"sur").start();
  }
  void fail(){ int n=p.getInt("failures",0)+1;
    p.edit().putInt("failures",n).putLong("backoffUntil",
      System.currentTimeMillis()+Math.min(THROTTLE,60_000L<<(Math.min(n-1,10)))).apply(); }

  private String checkOnce() throws Exception {
    synchronized(STATE_LOCK){if(p.contains("provisional"))return "pending-boot";}
    long now=System.currentTimeMillis();
    if(now-p.getLong("lastCheck",0)<THROTTLE) return "throttled";
    if(now<p.getLong("backoffUntil",0)) return "backoff";
    HttpURLConnection c=(HttpURLConnection)new URL(MANIFEST_URL).openConnection();
    c.setConnectTimeout(10000); c.setReadTimeout(15000);
    String etag=p.getString("etag",null); if(etag!=null) c.setRequestProperty("If-None-Match",etag);
    // deliberately NO Accept-Encoding header
    if(c.getResponseCode()==304){ p.edit().putLong("lastCheck",now).putInt("failures",0).apply(); return "304"; }
    if(c.getResponseCode()!=200){ fail(); return "http"; }
    byte[] raw=readAll(c.getInputStream(),256*1024);
    JSONObject m=new JSONObject(new String(raw,StandardCharsets.UTF_8));
    if(!verify(m) || !valid(m)){ fail(); return "untrusted"; }
    String gate=gates(m,now); if(gate!=null){ p.edit().putLong("lastCheck",now).apply(); return "gated:"+gate; }
    String id=m.getString("releaseId");
    if(id.equals(p.getString("current",""))){ store(c,now); return "current"; }
    if(p.getStringSet("quarantine",Collections.emptySet()).contains(id)) return "quarantined";
    JSONArray files=m.getJSONArray("files"); long delta=0; List<JSONObject> missing=new ArrayList<>();
    for(int i=0;i<files.length();i++){ JSONObject f=files.getJSONObject(i);
      if(!validObject(f)){ missing.add(f); delta+=f.getLong("sizeBytes"); } }
    if(delta>HARD_MAX) return "too-large";
    ConnectivityManager cm=(ConnectivityManager)ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
    if(cm!=null && cm.isActiveNetworkMetered() && delta>METERED_MAX) return "deferred-metered";
    for(JSONObject f:missing){ HttpURLConnection b=(HttpURLConnection)
        new URL(m.getString("blobBaseUrl")+f.getString("sha256")).openConnection();
      b.setConnectTimeout(10000); b.setReadTimeout(30000);
      if(b.getResponseCode()!=200){ fail(); return "blob-http"; }
      byte[] d=readAll(b.getInputStream(),(int)HARD_MAX);
      if(d.length!=f.getLong("sizeBytes") || !sha256(d).equals(f.getString("sha256"))){ fail(); return "corrupt"; }
      File object=new File(new File(root,"objects"),f.getString("sha256"));
      File temp=new File(object.getPath()+".partial"); Files.write(temp.toPath(),d);
      Files.move(temp.toPath(),object.toPath(),StandardCopyOption.REPLACE_EXISTING); }
    File slot=new File(new File(root,"slots"),id); slot.mkdirs();
    Files.deleteIfExists(new File(slot,".complete").toPath());
    for(int i=0;i<files.length();i++){ JSONObject f=files.getJSONObject(i);
      File dst=new File(slot,f.getString("path"));
      if(!dst.getCanonicalPath().startsWith(slot.getCanonicalPath()+File.separator)){ fail(); return "escape"; }
      dst.getParentFile().mkdirs();
      if(!validObject(f)){fail();return "corrupt-cache";}
      Files.copy(new File(new File(root,"objects"),f.getString("sha256")).toPath(),dst.toPath(),
        StandardCopyOption.REPLACE_EXISTING); }
    Files.write(new File(slot,".complete").toPath(),new byte[0]); // complete LAST
    synchronized(STATE_LOCK){
      if(p.contains("provisional"))return "pending-boot";
      p.edit().putString("provisional",id).putInt("pendingBuild",m.getInt("buildNumber"))
      .putLong("healthTimeoutMs",m.getJSONObject("health").getLong("timeoutMs"))
      .putString("etag",c.getHeaderField("ETag")).putLong("lastCheck",now).putInt("failures",0).commit();
    }
    return "staged"; }
  boolean validObject(JSONObject f) throws Exception{
    File file=new File(new File(root,"objects"),f.getString("sha256"));
    if(!file.isFile()||file.length()!=f.getLong("sizeBytes")||file.length()>HARD_MAX)return false;
    try(InputStream in=new FileInputStream(file)){return sha256(readAll(in,(int)HARD_MAX)).equals(f.getString("sha256"));}
  }
  void store(HttpURLConnection c,long now){ p.edit().putString("etag",c.getHeaderField("ETag"))
      .putLong("lastCheck",now).putInt("failures",0).apply(); }

  static boolean verify(JSONObject m){
    try{ JSONObject s=m.getJSONObject("signature");
      if(!"ecdsa-p256-sha256".equals(s.getString("algorithm"))||!KEY_ID.equals(s.getString("keyId"))) return false;
      byte[] sig=Base64.decode(s.getString("value"),Base64.DEFAULT); if(!isDer(sig)) return false;
      JSONObject copy=new JSONObject(m.toString()); copy.remove("signature");
      PublicKey k=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(
        Base64.decode(PUBLIC_KEY_B64,Base64.DEFAULT)));
      Signature v=Signature.getInstance("SHA256withECDSA"); v.initVerify(k);
      v.update(canonical(copy).getBytes(StandardCharsets.UTF_8)); return v.verify(sig);
    }catch(Exception e){ return false; } }
  static boolean isDer(byte[] b){ if(b.length<8||b.length>72||b[0]!=0x30||b[1]!=b.length-2) return false;
    int p=2; for(int n=0;n<2;n++){ if(p+2>b.length||b[p]!=2) return false; int l=b[p+1];
      if(l<=0||l>33||p+2+l>b.length||(b[p+2]&0x80)!=0) return false; p+=2+l; } return p==b.length; }
  static final Set<String> TOP=new HashSet<>(Arrays.asList("schemaVersion appId channel releaseId version buildNumber createdAt expiresAt minNativeVersion minSurVersion bridge entrypoint blobBaseUrl files totalSizeBytes rollout health signature".split(" ")));
  static boolean valid(JSONObject m){
    try{ for(Iterator<String> i=m.keys();i.hasNext();) if(!TOP.contains(i.next())) return false;
      if(m.getInt("schemaVersion")!=2||!"chatgptbackup".equals(m.getString("appId"))) return false;
      if(!safeId(m.getString("releaseId")))return false;
      if(!m.getString("blobBaseUrl").startsWith("https://")||!m.getString("blobBaseUrl").endsWith("/")) return false;
      JSONArray f=m.getJSONArray("files"); if(f.length()<1||f.length()>4096) return false;
      Set<String> seen=new HashSet<>(); long total=0; boolean entry=false;
      for(int i=0;i<f.length();i++){ JSONObject x=f.getJSONObject(i); String path=x.getString("path");
        if(path.startsWith("/")||path.contains("\\")||path.contains("//")) return false;
        for(String s:path.split("/")) if(s.isEmpty()||s.equals(".")||s.equals("..")) return false;
        if(!seen.add(path.toLowerCase())) return false;
        if(!x.getString("sha256").matches("[0-9a-f]{64}")) return false;
        long size=x.getLong("sizeBytes"); if(size<0||size>HARD_MAX||Long.MAX_VALUE-total<size)return false;
        total+=size; if(path.equals(m.getString("entrypoint"))) entry=true; }
      return entry && total==m.getLong("totalSizeBytes");
    }catch(Exception e){ return false; } }
  String gates(JSONObject m,long now) throws Exception {
    if(!"stable".equals(m.getString("channel"))) return "channel";
    int build=m.getInt("buildNumber"), current=p.getInt("buildNumber",0);
    if(build<current||(build==current&&!m.getString("releaseId").equals(p.getString("current",""))))return "downgrade";
    if(compareVersion(BuildConfig.VERSION_NAME,m.getString("minNativeVersion"))<0||compareVersion("0.1.0",m.getString("minSurVersion"))<0)return "native-too-old";
    JSONObject br=m.getJSONObject("bridge"); if(1<br.getInt("min")||1>br.getInt("max")) return "bridge";
    if(!m.isNull("expiresAt")){ SimpleDateFormat f=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US);
      f.setTimeZone(TimeZone.getTimeZone("UTC")); f.setLenient(false);
      if(f.parse(m.getString("expiresAt")).getTime()<=now) return "expired"; }
    byte[] h=MessageDigest.getInstance("SHA-256").digest(
      (p.getString("installId","")+":"+m.getString("releaseId")).getBytes(StandardCharsets.UTF_8));
    long bucket=((h[0]&0xffL)<<24)|((h[1]&0xffL)<<16)|((h[2]&0xffL)<<8)|(h[3]&0xffL);
    if(bucket%100>=m.getJSONObject("rollout").getInt("percent")) return "rollout";
    return null; }
  static int compareVersion(String a,String b){
    if(!a.matches("[0-9]+[.][0-9]+[.][0-9]+")||!b.matches("[0-9]+[.][0-9]+[.][0-9]+"))throw new IllegalArgumentException("invalid version");
    String[] x=a.split("[.]"),y=b.split("[.]");
    for(int i=0;i<3;i++){int c=new java.math.BigInteger(x[i]).compareTo(new java.math.BigInteger(y[i]));if(c!=0)return c;}return 0;
  }
  static String sha256(byte[] d) throws Exception { StringBuilder s=new StringBuilder();
    for(byte b:MessageDigest.getInstance("SHA-256").digest(d)) s.append(String.format("%02x",b)); return s.toString(); }
  static byte[] readAll(InputStream in,int max) throws Exception { ByteArrayOutputStream o=new ByteArrayOutputStream();
    byte[] b=new byte[8192]; int n; while((n=in.read(b))>0){ o.write(b,0,n); if(o.size()>max) throw new IOException("too large"); } return o.toByteArray(); }
  // Canonical JSON: sorted keys (UTF-16), safe ints only — must match shared/sur.mjs
  static String canonical(Object v) throws Exception {
    if(v==null||v==JSONObject.NULL) return "null";
    if(v instanceof Boolean) return v.toString();
    if(v instanceof Integer||v instanceof Long) return v.toString();
    if(v instanceof Number) throw new IllegalArgumentException("non-integer in signed manifest");
    if(v instanceof String){ String s=(String)v; StringBuilder o=new StringBuilder("\"");
      for(int i=0;i<s.length();i++){ char c=s.charAt(i);
        if(c=='"')o.append("\\\""); else if(c=='\\')o.append("\\\\");
        else if(c=='\b')o.append("\\b"); else if(c=='\f')o.append("\\f");
        else if(c=='\n')o.append("\\n"); else if(c=='\r')o.append("\\r");
        else if(c=='\t')o.append("\\t"); else if(c<0x20)o.append(String.format("\\u%04x",(int)c));
        else o.append(c); } return o.append('"').toString(); }
    if(v instanceof JSONArray){ JSONArray a=(JSONArray)v; List<String> x=new ArrayList<>();
      for(int i=0;i<a.length();i++) x.add(canonical(a.get(i))); return "["+String.join(",",x)+"]"; }
    JSONObject o=(JSONObject)v; List<String> ks=new ArrayList<>();
    for(Iterator<String> i=o.keys();i.hasNext();) ks.add(i.next()); Collections.sort(ks);
    List<String> x=new ArrayList<>(); for(String k:ks) x.add(canonical(k)+":"+canonical(o.get(k)));
    return "{"+String.join(",",x)+"}"; }
}
