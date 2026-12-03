package com.grandeur5w.activesound;
import java.io.*;

/** The only supported command is the read-only literal "version". */
public final class VersionProtocol {
 private VersionProtocol(){}
 private static void word(OutputStream out,int n)throws IOException{for(int s=0;s<32;s+=8)out.write(n>>>s&255);}
 private static int word(InputStream in)throws IOException{int n=0;for(int s=0;s<32;s+=8){int v=in.read();if(v<0)throw new EOFException();n|=v<<s;}return n;}
 public static byte[] request()throws IOException{
  ByteArrayOutputStream out=new ByteArrayOutputStream(23);out.write(new byte[]{'N','E','M',1});word(out,0);word(out,1);byte[] a="version".getBytes("UTF-8");word(out,a.length);out.write(a);return out.toByteArray();
 }
 public static String reply(InputStream in)throws IOException{
  int code=word(in),length=word(in);if(length<1||length>128)throw new IOException("version reply bounds");
  byte[] b=new byte[length];for(int at=0;at<length;){int n=in.read(b,at,length-at);if(n<=0)throw new EOFException();at+=n;}
  String version=new String(b,"UTF-8").trim();if(code!=0||!version.matches("[0-9]+\\.[0-9]+(?:\\.[0-9]+)?"))throw new IOException("version response");return version;
 }
}
