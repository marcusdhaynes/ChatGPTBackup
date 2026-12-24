package com.somniel.chatgptbackup.preview;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.security.*;
import java.security.interfaces.ECPublicKey;
import java.security.spec.*;
import java.util.Base64;
import java.util.Arrays;
/** Offline passive signed-help feasibility only. No network, archive access, disk writes, or activation. */
final class PassiveContent {
 static final String PRODUCTION_PIN="";
 static final String KEY_ID="chatgptbackup-passive-2026-1";
 static final String LEGACY="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEA0fCB3qZud+CflzAu+VH17+TOp1UrrFOyNGmkoZ/ItM9VtG+VlQ0r2mcIgtsjUJslwfSAM+UXjkCVZmDCjR/wA==";
 static final String METABOLIC="MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEXV8TJ1SgOPkgouYQIo69wVa5W88suuSOtl/JAbCqVMMJ3yrAzGnSF+K/ZuZAk4fWzHRdHD63zQ/jhatnwZpb+Q==";
 static final int MAX=16384;
 static final class Help {
  final long version;final String title,body;
  Help(long v,String t,String b){version=v;title=t;body=b;}
 }
 static Help verifyProduction(byte[] file,long floor)throws Exception{return verify(file,PRODUCTION_PIN,floor);}
 // Review fixture function: no caller supplied pin is accepted by a production UI.
 static Help verify(byte[] file,String pin,long floor)throws Exception{
  if(pin==null||pin.isEmpty())throw new SecurityException("passive content disabled");
  if(pin.equals(LEGACY)||pin.equals(METABOLIC))throw new SecurityException("cross-app pin");
  if(file==null||file.length==0||file.length>MAX)throw new SecurityException("size");
  String raw=utf8(file);
  String[] a=raw.split("\n",-1);
  if(a.length!=9||!a[8].isEmpty()||!a[0].equals("CHATGPTBACKUP-PASSIVE-1")||!a[1].equals("appId=chatgptbackup")||!a[2].equals("keyId="+KEY_ID)||!a[3].matches("version=[1-9][0-9]{0,8}")||!a[4].equals("kind=help-text")||!a[5].startsWith("title=")||!a[6].startsWith("body=")||!a[7].startsWith("signature="))throw new SecurityException("schema/scope");
  long version=Long.parseLong(a[3].substring(8));if(version<=floor)throw new SecurityException("stale version");
  byte[] sig=decode(a[7].substring(10)),spki=decode(pin);
  if(sig.length<8||sig.length>72||sig[0]!=0x30||sig[1]!=sig.length-2)throw new SecurityException("signature DER");
  PublicKey pk=KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(spki));
  if(!(pk instanceof ECPublicKey)||!Arrays.equals(pk.getEncoded(),spki))throw new SecurityException("canonical P256 pin");
  AlgorithmParameters ap=AlgorithmParameters.getInstance("EC");ap.init(new ECGenParameterSpec("secp256r1"));
  ECParameterSpec want=ap.getParameterSpec(ECParameterSpec.class),actual=((ECPublicKey)pk).getParams();
  if(!want.getCurve().equals(actual.getCurve())||!want.getGenerator().equals(actual.getGenerator())||!want.getOrder().equals(actual.getOrder())||want.getCofactor()!=actual.getCofactor())throw new SecurityException("P256 only");
  String signed=String.join("\n",Arrays.copyOf(a,7))+"\n";
  Signature verifier=Signature.getInstance("SHA256withECDSA");verifier.initVerify(pk);verifier.update(signed.getBytes(StandardCharsets.UTF_8));
  if(!verifier.verify(sig))throw new SecurityException("untrusted");
  String title=utf8(decode(a[5].substring(6))),body=utf8(decode(a[6].substring(5)));
  plain(title,80,false);plain(body,4096,true);
  return new Help(version,title,body);
 }
 static byte[] decode(String s){byte[] b=Base64.getDecoder().decode(s);if(!Base64.getEncoder().encodeToString(b).equals(s))throw new SecurityException("base64 canonical");return b;}
 static String utf8(byte[] b)throws CharacterCodingException{return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString();}
 static void plain(String s,int max,boolean multiline){
  if(s.length()==0||s.length()>max||s.indexOf('<')>=0||s.indexOf('>')>=0||s.matches("(?is).*(?:https?://|javascript:|data:|file:|content:).*"))throw new SecurityException("passive plain text only");
  for(int i=0;i<s.length();i++){char c=s.charAt(i);if(Character.isISOControl(c)&&!(multiline&&c=='\n'))throw new SecurityException("control character");}
 }
}
