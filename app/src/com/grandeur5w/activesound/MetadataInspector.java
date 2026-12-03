package com.grandeur5w.activesound;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Lists method shapes without constructing services, initializing classes or invoking getters. */
public final class MetadataInspector {
 private MetadataInspector(){}
 public static Class<?> lookup(String name,ClassLoader loader)throws ClassNotFoundException{
  return Class.forName(name,false,loader);
 }
 public static List<String> relevantMethods(Class<?> type){
  ArrayList<String> out=new ArrayList<String>();
  for(Method m:type.getDeclaredMethods()){
   String n=m.getName(),s=n.toLowerCase(Locale.US);
   if(!Modifier.isPublic(m.getModifiers())||Modifier.isStatic(m.getModifiers())||!(s.startsWith("get")||s.startsWith("is")))continue;
   if(!(s.contains("rpm")||s.contains("accel")||s.contains("speed")||s.contains("gear")||s.contains("brake")||s.contains("cylprsr")||s.contains("engine")||s.contains("datafloat")))continue;
   StringBuilder b=new StringBuilder(m.getReturnType().getName()).append(' ').append(n).append('(');
   Class<?>[] a=m.getParameterTypes();for(int i=0;i<a.length;i++){if(i>0)b.append(',');b.append(a[i].getName());}out.add(b.append(')').toString());
  }
  Collections.sort(out);if(out.size()>80)return new ArrayList<String>(out.subList(0,80));return out;
 }
}
