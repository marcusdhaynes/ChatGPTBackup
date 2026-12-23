package com.somniel.sur.chatgptbackup;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.File;
import java.nio.file.Files;
import java.util.Collections;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class SurBootStateTest {
  private Context ctx;
  private SharedPreferences prefs;
  private File root;
  private static final String OLD="fixture-confirmed", NEXT="fixture-next", OTHER="fixture-other";

  @Before public void setup() throws Exception {
    ctx=ApplicationProvider.getApplicationContext();
    // Never touch a release install or user data.
    assertTrue(ctx.getPackageName().endsWith(".fixture"));
    root=new File(ctx.getFilesDir(),"sur");
    prefs=ctx.getSharedPreferences("sur",0);
    assertTrue(prefs.edit().clear().putString("installId","synthetic-install")
      .putString("current",OLD).putInt("buildNumber",1).commit());
    slot(OLD);
    slot(NEXT);
    slot(OTHER);
  }
  private File slot(String id)throws Exception{
    File d=new File(new File(root,"slots"),id);d.mkdirs();
    Files.write(new File(d,".complete").toPath(),new byte[0]);
    return d;
  }
  private void stage(String id,int version,boolean booted){
    assertTrue(prefs.edit().putString("provisional",id).putInt("pendingBuild",version)
      .putBoolean("provisionalBooted",booted).commit());
  }
  @Test public void newlyStagedUpdateDoesNotAlterRunningBootOrAllowOldHealth() throws Exception{
    SurUpdater current=new SurUpdater(ctx);current.onBoot();
    assertEquals(OLD,current.activeSlot().getName());
    stage(NEXT,2,false);
    assertEquals(OLD,current.activeSlot().getName());
    assertFalse(current.provisional());
    current.healthOk();
    current.rollback();
    assertEquals(OLD,prefs.getString("current",""));
    assertEquals(NEXT,prefs.getString("provisional",""));
    assertFalse(prefs.getBoolean("provisionalBooted",false));
  }
  @Test public void healthOnlyPromotesExactLoadedProvisional() throws Exception{
    stage(NEXT,2,false);
    SurUpdater next=new SurUpdater(ctx);next.onBoot();
    assertTrue(next.provisional());
    assertEquals(NEXT,next.activeSlot().getName());
    stage(OTHER,3,true); // Simulate stale/replaced pending metadata: refuse cross-slot promotion.
    next.healthOk(); next.rollback();
    assertEquals(OLD,prefs.getString("current",""));
    assertEquals(OTHER,prefs.getString("provisional",""));
    stage(NEXT,2,true);
    next.healthOk();
    assertEquals(NEXT,prefs.getString("current",""));
    assertEquals(2,prefs.getInt("buildNumber",0));
    assertFalse(prefs.contains("provisional"));
    assertFalse(next.provisional());
    assertEquals(NEXT,next.activeSlot().getName());
  }
  @Test public void crashAndInvalidSlotRollbackBeforeBoot() throws Exception{
    stage(NEXT,2,true);
    SurUpdater recover=new SurUpdater(ctx);recover.onBoot();
    assertEquals(OLD,recover.activeSlot().getName());
    assertFalse(recover.provisional());
    assertTrue(prefs.getStringSet("quarantine",Collections.emptySet()).contains(NEXT));
    assertFalse(prefs.contains("provisional"));
    Files.deleteIfExists(new File(slot(OTHER),".complete").toPath());
    stage(OTHER,3,false);
    SurUpdater invalid=new SurUpdater(ctx);invalid.onBoot();
    assertEquals(OLD,invalid.activeSlot().getName());
    assertFalse(invalid.provisional());
    assertTrue(prefs.getStringSet("quarantine",Collections.emptySet()).contains(OTHER));
  }
  @Test public void explicitUnhealthyBootRollsBackOnlyLoadedSlot() throws Exception{
    stage(NEXT,2,false);
    SurUpdater next=new SurUpdater(ctx);next.onBoot();
    assertEquals(NEXT,next.activeSlot().getName());
    next.rollback();
    assertEquals(OLD,next.activeSlot().getName());
    assertFalse(next.provisional());
    assertFalse(prefs.contains("provisional"));
    assertTrue(prefs.getStringSet("quarantine",Collections.emptySet()).contains(NEXT));
  }
  @Test public void cachedObjectsMustMatchDigestAndSize() throws Exception{
    SurUpdater updater=new SurUpdater(ctx);
    byte[] bytes={1,2,3};String sha=SurUpdater.sha256(bytes);
    JSONObject f=new JSONObject().put("sha256",sha).put("sizeBytes",bytes.length);
    File object=new File(new File(root,"objects"),sha);
    Files.write(object.toPath(),bytes);
    assertTrue(updater.validObject(f));
    Files.write(object.toPath(),new byte[]{1,2,4});
    assertFalse(updater.validObject(f));
    assertFalse(SurUpdater.safeId("../escape"));
    assertTrue(SurUpdater.safeId("axiom-safe-1"));
    assertTrue(SurUpdater.compareVersion("1.0.0","1.0.1")<0);
    assertEquals(0,SurUpdater.compareVersion("0.1.0","0.1.0"));
  }
}
