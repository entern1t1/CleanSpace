package com.xz1.cleanspace;
import java.io.*;import java.nio.file.*;import java.nio.file.attribute.FileTime;import java.util.*;import java.util.concurrent.atomic.AtomicBoolean;
public class SafetyTest {
 static int checks;
 static void check(boolean ok,String msg){if(!ok)throw new AssertionError(msg);checks++;}
 static File f(File root,String rel,String content)throws Exception{File q=new File(root,rel);q.getParentFile().mkdirs();Files.write(q.toPath(),content.getBytes("UTF-8"));q.setLastModified(System.currentTimeMillis()-10*CleanerCore.DAY);return q;}
 static final Set<String> PKGS=new HashSet<>(Arrays.asList("com.example.known"));
 static CleanerCore.Rules rules(boolean complete,boolean deep){return new CleanerCore.Rules("private/keep",".bin,.tmp,.flac,.txt",CleanerCore.MB,false,PKGS,complete,deep);}
 static CleanerCore.Result scan(CleanerCore.Source s,CleanerCore.Rules r){return CleanerCore.scan(Collections.singletonList(s),r,new AtomicBoolean(),null);}
 static CleanerCore.Item item(CleanerCore.Result r,String path){for(CleanerCore.Item i:r.items.values())if(i.ref.node.path.equals(path))return i;return null;}
 static CleanerCore.Folder folder(CleanerCore.Result r,String path){for(CleanerCore.Folder f:r.folders.values())if(f.ref.node.path.equals(path))return f;return null;}
 static class MemorySource implements CleanerCore.Source{
  CleanerCore.Node entry;String key="initial";int deletes=0,lists=0;boolean denied;
  MemorySource(CleanerCore.Node n){entry=n;}
  public String label(){return "fixture";}
  public String key(){return key;}
  public CleanerCore.Node root(){return new CleanerCore.Node("root","","fixture",true,0,1000,false);}
  public List<CleanerCore.Node> children(CleanerCore.Node n)throws IOException{lists++;if(denied)throw new IOException("denied");return n.dir?Collections.singletonList(entry):Collections.emptyList();}
  public CleanerCore.Node stat(CleanerCore.Node n)throws Exception{if(denied)throw new IOException("denied");return entry;}
  public InputStream read(CleanerCore.Node n){return new ByteArrayInputStream(new byte[]{1});}
  public boolean delete(CleanerCore.Node n){deletes++;return true;}
 }
 public static void main(String[] args)throws Exception{
  File root=Files.createTempDirectory("cleanup-safe-fixture-").toFile();
  File old=f(root,"Android/media/com.missing.app/old.bin","test");
  f(root,"Android/media/com.example.known/old.bin","known");
  f(root,"Android/media/com.missing.app/photo.jpg","image");
  f(root,"Music/old.tmp","music");f(root,"Books/old.tmp","books");f(root,"Download/song.FLAC","song");f(root,"Download/a.txt","book");
  f(root,"private/keep/old.tmp","private");f(root,"cache/Pagespace/old.bin","cache");f(root,"cache/com.xz1.soundspace/old.bin","cache");f(root,"cache/old.tmp","temp");
  f(root,"one/two/three/four/five/deep.bin","deep");
  DirectSource s=new DirectSource(root,"fixture");
  CleanerCore.Result shallow=scan(s,rules(false,false)),deep=scan(s,rules(false,true)),known=scan(s,rules(true,true));
  check(shallow.limited&&shallow.partial,"bounded shallow");check(item(shallow,"one/two/three/four/five/deep.bin")==null,"shallow excludes deeper files");
  check(item(deep,"one/two/three/four/five/deep.bin")!=null&&!deep.limited,"deep includes deeper files");
  check(folder(shallow,"one/two/three/four")!=null&&!folder(shallow,"one/two/three/four").complete,"capped folder marked incomplete");
  check(folder(deep,"one").files==1&&folder(deep,"one").bytes==4&&folder(deep,"one").complete,"correct folder rollup");
  check(!folder(deep,"").complete,"root excludes protected directories");
  check(item(deep,"Android/media/com.missing.app/old.bin")!=null&&!item(deep,"Android/media/com.missing.app/old.bin").kinds.contains(CleanerCore.Kind.RESIDUAL),"no residual without explicit visibility");
  check(item(known,"Android/media/com.missing.app/old.bin").risk()==CleanerCore.Risk.HIGH,"known absence high risk");
  check(!item(known,"Android/media/com.example.known/old.bin").kinds.contains(CleanerCore.Kind.RESIDUAL),"installed app never residual");
  check(item(known,"Android/media/com.missing.app/photo.jpg")==null,"photo never orphan garbage");
  check(item(known,"cache/old.tmp").kinds.contains(CleanerCore.Kind.JUNK)&&item(known,"cache/old.tmp").risk()==CleanerCore.Risk.REVIEW,"overlapping user rule requires review");
  for(String x:Arrays.asList("Music/old.tmp","Books/old.tmp","Download/song.FLAC","Download/a.txt","private/keep/old.tmp","cache/Pagespace/old.bin","cache/com.xz1.soundspace/old.bin"))check(item(deep,x)==null,"hard protected "+x);
  File music=new File(root,"Music/old.tmp");DirectSource musicSource=new DirectSource(music.getParentFile(),"arbitrary label");check(scan(musicSource,rules(true,true)).items.isEmpty(),"direct root actual path protection");
  CleanerCore.Node musicNode=musicSource.stat(new CleanerCore.Node(music.getAbsolutePath(),"old.tmp","old.tmp",false,music.length(),music.lastModified(),true));
  CleanerCore.Item forgedMusic=new CleanerCore.Item(new CleanerCore.Ref(musicSource,musicNode));forgedMusic.kinds.add(CleanerCore.Kind.RULE);
  check(CleanerCore.delete(Collections.singletonList(forgedMusic),rules(true,true),new AtomicBoolean(),null).success==0&&music.exists(),"deletion defense independent of classification");
  check(!musicSource.delete(musicNode)&&music.exists(),"adapter defense");
  CleanerCore.Item oldItem=item(known,"Android/media/com.missing.app/old.bin");CleanerCore.Rules nowNoRule=new CleanerCore.Rules("", "", CleanerCore.MB,false,PKGS,false,true);
  check(CleanerCore.delete(Collections.singletonList(oldItem),nowNoRule,new AtomicBoolean(),null).success==0&&old.exists(),"deletion uses current rules and package visibility");
  File replacement=f(root,"Download/replace.bin","old");CleanerCore.Result before=scan(s,rules(false,true));CleanerCore.Item previous=item(before,"Download/replace.bin");File held=new File(root,"held.bin");Files.move(replacement.toPath(),held.toPath());f(root,"Download/replace.bin","new");Files.setLastModifiedTime(replacement.toPath(),FileTime.fromMillis(previous.ref.node.modified));
  check(CleanerCore.delete(Collections.singletonList(previous),rules(true,true),new AtomicBoolean(),null).success==0&&replacement.exists(),"same-size same-time replacement inode rejected");
  CleanerCore.Node noTime=new CleanerCore.Node("node","junk.bin","junk.bin",false,1,0,true,"identity");MemorySource mem=new MemorySource(noTime);
  check(item(scan(mem,rules(false,true)),"junk.bin")==null,"unknown time unavailable for destructive action");CleanerCore.Item forged=new CleanerCore.Item(new CleanerCore.Ref(mem,noTime));forged.kinds.add(CleanerCore.Kind.RULE);
  check(CleanerCore.delete(Collections.singletonList(forged),rules(true,true),new AtomicBoolean(),null).success==0&&mem.deletes==0,"unknown time not deletable");
  mem.entry=new CleanerCore.Node("node","junk.bin","junk.bin",false,1,1000,true,"identity");CleanerCore.Item selected=item(scan(mem,rules(true,true)),"junk.bin");check(selected!=null,"known metadata candidate");
  mem.key="changed";check(CleanerCore.delete(Collections.singletonList(selected),rules(true,true),new AtomicBoolean(),null).success==0&&mem.deletes==0,"source changed");
  selected=item(scan(mem,rules(true,true)),"junk.bin");mem.denied=true;check(CleanerCore.delete(Collections.singletonList(selected),rules(true,true),new AtomicBoolean(),null).success==0&&mem.deletes==0,"permission revocation");
  CleanerCore.Result blocked=scan(mem,rules(true,true));check(blocked.partial&&blocked.errors>0&&blocked.items.isEmpty()&&!folder(blocked,"").complete,"permission-denied subtree cannot be empty");
  AtomicBoolean canceled=new AtomicBoolean(true);mem.denied=false;check(CleanerCore.scan(Collections.singletonList(mem),rules(true,true),canceled,null).partial,"cancel before scan");
  check(CleanerCore.delete(Collections.singletonList(selected),rules(true,true),canceled,null).success==0&&mem.deletes==0,"cancel before delete");
  check(CleanerCore.hardProtected("primary:Books","root:"),"SAF ID scope protection");check(CleanerCore.hardProtected("root:Android/data/com.xz1.reader"),"SAF private cache ID");
  for(String name:Arrays.asList("covers","cover","reader-cache","music-cache","book-cache","sound-cache","stow","koofr","cleanspace-trash","clean-space","com.xz1.cleanspace"))check(CleanerCore.hardProtected("opaque:some/"+name+"/x"),"protected additional folder "+name);check(folder(deep,"").parentKey==null,"root hierarchy no parent");check(folder(deep,"one").parentKey.equals(folder(deep,"").ref.key()),"child hierarchy links to root");File m1=f(root,"Movies/.thumbnails/.database_uuid","same provider metadata");File m2=f(root,"Pictures/.thumbnails/.database_uuid","same provider metadata");
  File vis=f(root,"Pictures/thumbnails/database_uuid","same provider metadata");File hidden=f(root,"Downloads/.hidden.tmp","same provider metadata");File db=f(root,"Downloads/app.sqlite-wal","same provider metadata");File thumb=f(root,"Downloads/thumbdata4-123","same provider metadata");
  new File(root,"Movies/.thumbnails/empty").mkdirs();
  CleanerCore.Rules metaRules=new CleanerCore.Rules("",".tmp,.uuid,.sqlite-wal,.db,.database_uuid",CleanerCore.MB,true,PKGS,true,true);
  CleanerCore.Result metaScan=scan(s,metaRules);
  for(String x:Arrays.asList("Movies/.thumbnails/.database_uuid","Pictures/.thumbnails/.database_uuid","Pictures/thumbnails/database_uuid","Downloads/.hidden.tmp","Downloads/app.sqlite-wal","Downloads/thumbdata4-123","Movies/.thumbnails/empty"))check(item(metaScan,x)==null,"no metadata duplicate/custom/empty "+x);
  for(File file:Arrays.asList(m1,m2,vis,hidden,db,thumb)){CleanerCore.Node node=s.stat(new CleanerCore.Node(file.getAbsolutePath(),"",file.getName(),false,file.length(),file.lastModified(),true));CleanerCore.Item forgedMeta=new CleanerCore.Item(new CleanerCore.Ref(s,node));forgedMeta.kinds.add(CleanerCore.Kind.RULE);check(!forgedMeta.selectable(),"metadata hard protection "+file.getName());check(CleanerCore.delete(Collections.singletonList(forgedMeta),metaRules,new AtomicBoolean(),null).success==0&&file.exists(),"metadata deletion refusal "+file.getName());check(!s.delete(node)&&file.exists(),"metadata adapter refusal "+file.getName());}
  for(String name:Arrays.asList(".nomedia",".keep",".gitkeep",".database_uuid",".someHidden","database_uuid","metadata.json","app.db","app.sqlite3","app.sqlite3-shm","Thumbs.db","desktop.ini","thumbdata3"))check(CleanerCore.metadataName(name),"metadata predicate "+name);
  System.out.println(checks+" added cleaner safety checks passed");
 }
}
