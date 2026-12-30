package com.xz1.cleanspace;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
final class TrashStoreTest {
 static int checks=0; static void ok(boolean v){if(!v)throw new AssertionError("check "+checks);checks++;}
 static void fails(Throwing test)throws Exception{try{test.run();throw new AssertionError("expected refusal "+checks);}catch(IOException expected){checks++;}}
 interface Throwing {void run()throws Exception;}
 static final AtomicBoolean active=new AtomicBoolean(false);
 static final CleanerCore.Rules rules=new CleanerCore.Rules("",".tmp",CleanerCore.MB,true,Collections.emptySet());
 static CleanerCore.Item item(DirectSource s,Path p)throws Exception{CleanerCore.Item i=new CleanerCore.Item(new CleanerCore.Ref(s,s.node(p.toFile())));i.kinds.add(CleanerCore.Kind.RULE);return i;}
 static Path sample(Path p)throws Exception{Files.write(p,new byte[]{1,2,3,4,5});Files.setLastModifiedTime(p,FileTime.fromMillis(1700000000000L));return p;}
 public static void main(String[] args)throws Exception{
  Path temp=Files.createTempDirectory("clean-test-");Path originalRoot=Files.createDirectory(temp.resolve("source")),journal=Files.createDirectory(temp.resolve("journal"));DirectSource source=new DirectSource(originalRoot.toFile(),"Synthetic");TrashStore trash=new TrashStore(journal.toFile());
  Path a=sample(originalRoot.resolve("one.tmp"));CleanerCore.Item i=item(source,a);ok(trash.available(i,rules));TrashStore.Entry e=trash.move(i,rules,active);ok(!Files.exists(a));ok(trash.entries().size()==1);ok(e.bytes==5);ok(Files.exists(Paths.get(e.vault,"payload")));ok(trash.restore(e,rules));ok(Files.exists(a));ok(Arrays.equals(Files.readAllBytes(a),new byte[]{1,2,3,4,5}));ok(trash.entries().isEmpty());
  e=trash.move(item(source,a),rules,active);final TrashStore.Entry occupied=e;Files.write(a,new byte[]{9});fails(()->trash.restore(occupied,rules));ok(Files.readAllBytes(a)[0]==9);fails(()->trash.purge(occupied,rules));ok(Files.exists(Paths.get(occupied.vault,"payload")));Files.delete(a);
  ok(trash.restore(e,rules));
  e=trash.move(item(source,a),rules,active);ok(trash.purge(e,rules));ok(!Files.exists(a));ok(trash.entries().isEmpty());
  Path protect=Files.createDirectory(originalRoot.resolve("Music"));Path book=sample(protect.resolve("music.tmp"));ok(!trash.available(item(source,book),rules));fails(()->trash.move(item(source,book),rules,active));ok(Files.exists(book));
  Path changed=sample(originalRoot.resolve("changed.tmp"));CleanerCore.Item old=item(source,changed);Files.write(changed,new byte[]{88});fails(()->trash.move(old,rules,active));ok(Files.exists(changed));
  Path canceled=sample(originalRoot.resolve("cancel.tmp"));fails(()->trash.move(item(source,canceled),rules,new AtomicBoolean(true)));ok(Files.exists(canceled));
  Path b=sample(originalRoot.resolve("recovery.tmp"));e=trash.move(item(source,b),rules,active);trash.save(e.state("PENDING"));ok(trash.entries().get(0).state.equals("MOVED"));trash.save(e.state("RESTORING"));Path payload=Paths.get(e.vault,"payload");Files.createLink(b,payload);ok(trash.entries().get(0).state.equals("LINKED"));ok(trash.restore(e,rules));ok(Files.exists(b)&&!Files.exists(payload));
  Path c=sample(originalRoot.resolve("changed-quarantine.tmp"));e=trash.move(item(source,c),rules,active);final TrashStore.Entry tampered=e;Files.write(Paths.get(e.vault,"payload"),new byte[]{9,9,9,9,9});fails(()->trash.restore(tampered,rules));fails(()->trash.purge(tampered,rules));ok(Files.exists(Paths.get(e.vault,"payload")));
  Path d=sample(originalRoot.resolve("new-protection.tmp"));e=trash.move(item(source,d),rules,active);final TrashStore.Entry protectedLater=e;CleanerCore.Rules newRules=new CleanerCore.Rules("new-protection.tmp",".tmp",CleanerCore.MB,true,Collections.emptySet());fails(()->trash.restore(protectedLater,newRules));fails(()->trash.purge(protectedLater,newRules));ok(trash.restore(e,rules));
  Path rootFile=sample(originalRoot.resolve("root-change.tmp"));TrashStore.Entry changedRoot=trash.move(item(source,rootFile),rules,active);Path displaced=temp.resolve("source-original");Files.move(originalRoot,displaced);Files.createDirectory(originalRoot);fails(()->trash.restore(changedRoot,rules));fails(()->trash.purge(changedRoot,rules));ok(Files.exists(Paths.get(changedRoot.vault,"payload")));Files.delete(originalRoot);Files.move(displaced,originalRoot);ok(trash.restore(changedRoot,rules));
  TrashStore.History history=new TrashStore.History(temp.resolve("history").toFile());for(int n=0;n<83;n++)history.record("move",n,0,n*5);ok(history.entries().size()==80);ok(history.entries().get(0).count==82);history.record("../bad",1,0,99);ok(history.entries().get(0).count==82);history.clear();ok(history.entries().isEmpty());
  // Only test-generated paths inside the fresh temp root are cleaned up.
  try(java.util.stream.Stream<Path> files=Files.walk(temp)){files.sorted(Comparator.reverseOrder()).forEach(x->{try{Files.deleteIfExists(x);}catch(IOException ex){throw new UncheckedIOException(ex);}});}
  System.out.println("TrashStore "+checks+" safety/recovery/history checks passed.");
 }
}
