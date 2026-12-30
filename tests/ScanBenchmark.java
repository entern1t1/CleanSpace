package com.xz1.cleanspace;
import java.nio.file.*;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
final class ScanBenchmark{
 public static void main(String[] args)throws Exception{
  Path root=Files.createTempDirectory("clean-benchmark-");try{
   byte[] data=new byte[256];for(int i=0;i<40;i++){Path d=Files.createDirectory(root.resolve("folder-"+i));for(int j=0;j<50;j++)Files.write(d.resolve("file-"+j+".bin"),data);}
   DirectSource source=new DirectSource(root.toFile(),"Synthetic");
   for(boolean deep:new boolean[]{false,true}){ArrayList<Long> times=new ArrayList<>();for(int n=0;n<6;n++){long start=System.nanoTime();CleanerCore.Result r=CleanerCore.scan(Collections.singletonList(source),new CleanerCore.Rules("","",100*CleanerCore.MB,false,Collections.emptySet(),false,deep),new AtomicBoolean(),null);if(r.files!=2000)throw new AssertionError("file count");if(n>0)times.add(System.nanoTime()-start);}
    Collections.sort(times);System.out.printf(Locale.ROOT,"%s synthetic 2000 files median %.1f ms, max %.1f ms (5 warmed host disk scans)%n",deep?"deep":"shallow",times.get(2)/1e6,times.get(4)/1e6);}
  }finally{try(java.util.stream.Stream<Path> files=Files.walk(root)){files.sorted(Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(Exception e){throw new RuntimeException(e);}});}}
 }
}
