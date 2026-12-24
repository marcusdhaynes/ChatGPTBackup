package com.somniel.chatgptbackup.preview;
import java.security.*;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import java.nio.charset.StandardCharsets;
final class PassiveContentFixture {
 static final Base64.Encoder B=Base64.getEncoder();
 static byte[] bytes(String s){return s.getBytes(StandardCharsets.UTF_8);}
 static String b64(String s){return B.encodeToString(bytes(s));}
 static byte[] signed(KeyPair k,long version,String title,String body)throws Exception{
  String p="CHATGPTBACKUP-PASSIVE-1\nappId=chatgptbackup\nkeyId=chatgptbackup-passive-2026-1\nversion="+version+"\nkind=help-text\ntitle="+b64(title)+"\nbody="+b64(body)+"\n";
  Signature s=Signature.getInstance("SHA256withECDSA");s.initSign(k.getPrivate());s.update(bytes(p));
  return bytes(p+"signature="+B.encodeToString(s.sign())+"\n");
 }
 interface Throwing{void run()throws Exception;}
 static void denied(Throwing t)throws Exception{try{t.run();}catch(SecurityException|IllegalArgumentException e){return;}throw new AssertionError("Expected rejection");}
 public static void main(String[] args)throws Exception{
  KeyPairGenerator gen=KeyPairGenerator.getInstance("EC");gen.initialize(new ECGenParameterSpec("secp256r1"));KeyPair fixture=gen.generateKeyPair(),other=gen.generateKeyPair();
  String pin=B.encodeToString(fixture.getPublic().getEncoded()),wrong=B.encodeToString(other.getPublic().getEncoded());
  byte[] file=signed(fixture,2,"Local help","Open a local archive.\nNo upload.");
  PassiveContent.Help h=PassiveContent.verify(file,pin,1);if(h.version!=2||!h.title.equals("Local help")||!h.body.equals("Open a local archive.\nNo upload."))throw new AssertionError("passive data");
  denied(()->PassiveContent.verifyProduction(file,0));
  denied(()->PassiveContent.verify(file,wrong,0));
  denied(()->PassiveContent.verify(file,PassiveContent.LEGACY,0));
  denied(()->PassiveContent.verify(file,PassiveContent.METABOLIC,0));
  denied(()->PassiveContent.verify(file,pin,2));
  denied(()->PassiveContent.verify(bytes(new String(file,StandardCharsets.UTF_8).replace("appId=chatgptbackup","appId=axiom")),pin,0));
  denied(()->PassiveContent.verify(bytes(new String(file,StandardCharsets.UTF_8).replace("version=2","version=3")),pin,0));
  denied(()->PassiveContent.verify(signed(fixture,3,"Help","<script>alert(1)</script>"),pin,2));
  denied(()->PassiveContent.verify(signed(fixture,3,"Help","https://example.invalid/upload"),pin,2));
  denied(()->PassiveContent.verify(new byte[16385],pin,0));
  System.out.println("PASS disabled production, scoped P256 passive plain help, wrong pin/shared pin, cross-app, stale, tamper, HTML/URL and oversize rejection");
 }
}
