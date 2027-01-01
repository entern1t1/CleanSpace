package com.xz1.cleanspace;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
public final class MigrationCoreTest {
 static int checks;
 static void yes(boolean v){if(!v)throw new AssertionError("migration check "+checks);checks++;}
 public static void main(String[] args)throws Exception{
  CleanerCore.Rules rules=new CleanerCore.Rules("",".tmp",CleanerCore.MB,true,Collections.emptySet());
  for(String pkg:new String[]{"com.xz1.cleanspace","com.xz1.cleanspace.next"}){
   for(String category:new String[]{"data","media","obb"}){
    String path="Android/"+category+"/"+pkg+"/cache/old.tmp";
    CleanerCore.Node node=new CleanerCore.Node("fixture:"+path,path,"old.tmp",false,1,System.currentTimeMillis()-10*CleanerCore.DAY,true,"fixture");
    yes(CleanerCore.hardProtected(path));yes(rules.protectedPath("",path));yes(!rules.custom(node));yes(!rules.junk(node,System.currentTimeMillis()));
   }
  }
  yes(!CleanerCore.hardProtected("Download/test.tmp"));
  System.out.println(checks+" old/private/new shared path protection checks passed");
 }
}
